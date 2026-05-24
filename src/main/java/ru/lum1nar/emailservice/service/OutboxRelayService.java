package ru.lum1nar.emailservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ru.lum1nar.emailservice.entity.Email;
import ru.lum1nar.emailservice.entity.EmailStatus;
import ru.lum1nar.emailservice.repository.EmailRepository;
import ru.lum1nar.emailservice.service.kafka.KafkaProducer;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Реализует паттерн Transactional Outbox.
 *
 * Каждые 3 секунды читает PENDING-письма, переводит их в QUEUED и после
 * коммита транзакции публикует ID в Kafka. Это гарантирует, что Kafka
 * не получит сообщение, если БД откатилась.
 *
 * Recovery Job каждую минуту возвращает письма, зависшие в QUEUED/SENDING
 * дольше 10 минут, обратно в PENDING.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxRelayService {

    // private static final int BATCH_SIZE = 50;
    private static final int STUCK_MINUTES = 10;

    private final EmailRepository emailRepository;
    private final KafkaProducer kafkaProducer;

    @Scheduled(fixedDelay = 3000)
    @Transactional
    public void processOutbox() {
        List<Email> pendingEmails = emailRepository
                .findTop50ByStatusOrderByUpdatedAtAsc(EmailStatus.PENDING);

        if (pendingEmails.isEmpty()) {
            return;
        }

        log.info("OutboxRelay: обрабатываем {} писем", pendingEmails.size());

        for (Email email : pendingEmails) {
            try {
                email.setStatus(EmailStatus.QUEUED);
                emailRepository.save(email);

                final Long emailId = email.getId();
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        kafkaProducer.sendToQueue(emailId);
                        log.debug("Email #{} отправлен в Kafka после коммита", emailId);
                    }
                });
            } catch (Exception e) {
                log.error("Ошибка обработки email #{} в Outbox, прерываем батч", email.getId(), e);
                break;
            }
        }
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void recoverStuckEmails() {
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(STUCK_MINUTES);

        List<Email> stuck = emailRepository.findByStatusInAndUpdatedAtBefore(
                List.of(EmailStatus.SENDING, EmailStatus.QUEUED), threshold);

        if (stuck.isEmpty()) {
            return;
        }

        log.warn("OutboxRelay Recovery: найдено {} зависших писем, возвращаем в PENDING", stuck.size());

        for (Email email : stuck) {
            // FIX: сохраняем исходный статус ДО его изменения,
            // иначе email.getStatus() вернёт уже новый статус PENDING
            String stuckStatusName = email.getStatus().name();

            email.setStatus(EmailStatus.PENDING);
            email.setLastError("Recovered from stuck " + stuckStatusName
                    + " state after " + STUCK_MINUTES + " minutes");
        }

        emailRepository.saveAll(stuck);
    }
}