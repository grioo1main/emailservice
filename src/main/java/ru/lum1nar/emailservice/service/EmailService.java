package ru.lum1nar.emailservice.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import ru.lum1nar.emailservice.dto.EmailRequest;
import ru.lum1nar.emailservice.entity.Email;
import ru.lum1nar.emailservice.entity.EmailAttachment;
import ru.lum1nar.emailservice.entity.EmailStatus;
import ru.lum1nar.emailservice.entity.FailType;
import ru.lum1nar.emailservice.exception.BusinessValidationException;
import ru.lum1nar.emailservice.exception.ErrorCode;
import ru.lum1nar.emailservice.exception.IntegrationException;
import ru.lum1nar.emailservice.exception.NotFoundException;
import ru.lum1nar.emailservice.repository.EmailRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private static final long MAX_ATTACHMENT_SIZE = 5 * 1024 * 1024; // 5 MB

    private final JavaMailSender mailSender;
    private final EmailRepository repository;
    private final MinioStorageService minioStorageService;

    @Value("${spring.mail.username}")
    private String fromAddress;

    @Transactional
    public Email createEmailAndSaveFile(EmailRequest request, List<MultipartFile> files) {
        Email email = Email.builder()
                .body(request.getBody() != null ? request.getBody() : "")
                .recipientEmail(request.getRecipientEmail())
                .subject(request.getSubject())
                .attemptCount(0)
                .isHtml(Boolean.TRUE.equals(request.getIsHtml()))
                .status(EmailStatus.PENDING)
                .replyTo(request.getReplyTo())
                .priority(request.getPriority() != null ? request.getPriority() : 5)
                .build();

        if (files != null && !files.isEmpty()) {
            for (MultipartFile file : files) {
                if (file.isEmpty()) continue;

                if (file.getSize() > MAX_ATTACHMENT_SIZE) {
                    throw new BusinessValidationException(
                            ErrorCode.FILE_TOO_LARGE,
                            Map.of("file", file.getOriginalFilename(), "maxSize", "5MB"));
                }

                String fileKey = minioStorageService.uploadFile(file);

                EmailAttachment attachment = EmailAttachment.builder()
                        .contentType(file.getContentType())
                        .filename(file.getOriginalFilename())
                        .path(fileKey)
                        .size(file.getSize())
                        .email(email)
                        .build();

                email.getAttachments().add(attachment);
            }
        }

        email = repository.save(email);
        log.info("Email #{} создан, вложений: {}", email.getId(), email.getAttachments().size());
        return email;
    }

    /**
     * Атомарно захватывает письмо для отправки (pessimistic write lock).
     * Защита от двойной отправки при параллельной обработке Kafka-сообщений.
     *
     * @return true — письмо уже обрабатывается, пропустить; false — захвачено успешно
     */
    @Transactional
    public boolean tryClaimForSending(Long emailId) {
        Email email = repository.findByIdWithLock(emailId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.EMAIL_NOT_FOUND,
                        Map.of("emailId", emailId)));

        if (email.getStatus() != EmailStatus.PENDING && email.getStatus() != EmailStatus.QUEUED) {
            return true;
        }

        email.setStatus(EmailStatus.SENDING);
        repository.save(email);
        return false;
    }

    @Transactional
    public void sendEmail(Long emailId) {
        Email email = repository.findById(emailId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.EMAIL_NOT_FOUND,
                        Map.of("emailId", emailId)));
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(email.getRecipientEmail());
            helper.setFrom(fromAddress);
            helper.setSubject(email.getSubject());
            helper.setText(email.getBody() != null ? email.getBody() : "",
                    Boolean.TRUE.equals(email.getIsHtml()));

            if (email.getReplyTo() != null && !email.getReplyTo().isBlank()) {
                helper.setReplyTo(email.getReplyTo());
            }

            attachFiles(helper, email);
            mailSender.send(message);

            email.setStatus(EmailStatus.SENT);
            email.setSentAt(LocalDateTime.now());
            email.setLastError(null);
            repository.save(email);

            log.info("Email #{} успешно отправлен на {}", email.getId(), email.getRecipientEmail());

        } catch (Exception e) {
            // FIX: объединены два идентичных catch-блока (MessagingException + Exception)
            // MessagingException является подклассом Exception, поведение не изменилось
            log.error("Ошибка при отправке email #{}: {}", emailId, e.getMessage(), e);
            throw new IntegrationException(ErrorCode.SMTP_ERROR, Map.of("emailId", emailId), e);
        }
    }

    @Transactional
    public void markAsFailed(Long emailId, String error, Integer attemptCount, FailType failType) {
        Email email = repository.findById(emailId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.EMAIL_NOT_FOUND,
                        Map.of("emailId", emailId)));

        email.setStatus(EmailStatus.DLT);
        email.setLastError(truncate(error, 500));
        email.setAttemptCount(attemptCount);
        email.setFailType(failType);
        repository.save(email);

        log.warn("Email #{} переведён в DLT после {} попыток. Ошибка: {}", emailId, attemptCount, error);
    }

    public List<Email> getDltEmails() {
        return repository.findByStatus(EmailStatus.DLT);
    }

    @Transactional
    public void manualRetry(Long emailId) {
        Email email = repository.findById(emailId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.EMAIL_NOT_FOUND,
                        Map.of("emailId", emailId)));

        email.setStatus(EmailStatus.PENDING);
        email.setAttemptCount(0);
        email.setLastError(null);
        email.setFailType(null);
        repository.save(email);

        log.info("Email #{} поставлен на ручной retry", emailId);
    }

    private void attachFiles(MimeMessageHelper helper, Email email) throws MessagingException {
        List<EmailAttachment> attachments = email.getAttachments();
        if (attachments == null || attachments.isEmpty()) {
            return;
        }
        for (EmailAttachment att : attachments) {
            try {
                ByteArrayResource fileData = minioStorageService.downloadFileForEmail(att.getPath());
                helper.addAttachment(att.getFilename(), fileData);
                log.debug("Вложение '{}' прикреплено к письму #{}", att.getFilename(), email.getId());
            } catch (Exception e) {
                log.error("Не удалось скачать вложение '{}' из MinIO для письма #{}",
                        att.getPath(), email.getId(), e);
                throw new IntegrationException(
                        ErrorCode.SMTP_ERROR,
                        Map.of("emailId", email.getId(), "fileKey", att.getPath()),
                        e);
            }
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) return null;
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}