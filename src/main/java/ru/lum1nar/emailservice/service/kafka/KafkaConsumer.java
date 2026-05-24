package ru.lum1nar.emailservice.service.kafka;

import jakarta.mail.AuthenticationFailedException;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;

import ru.lum1nar.emailservice.entity.FailType;
import ru.lum1nar.emailservice.service.EmailService;

/**
 * Kafka-консьюмер топика {@code email-send}.
 *
 * Использует @RetryableTopic: 5 попыток с экспоненциальным back-off (1s → 4s → 16s → 64s).
 * После исчерпания попыток сообщение уходит в DLT и обрабатывается {@link #handleDlt}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KafkaConsumer {

    private final EmailService emailService;

    @RetryableTopic(
            attempts = "5",
            backOff = @BackOff(delay = 1000, multiplier = 4.0, maxDelay = 64000),
            retryTopicSuffix = "-retry",
            dltTopicSuffix = "-dlt",
            autoCreateTopics = "true",
            exclude = {
                    AuthenticationFailedException.class,
                    EntityNotFoundException.class,
                    java.io.FileNotFoundException.class
            }
    )
    @KafkaListener(topics = "email-send", groupId = "email-sender-group")
    public void onMessage(
            ConsumerRecord<String, Long> record,
            Acknowledgment ack,
            @Header(name = KafkaHeaders.DELIVERY_ATTEMPT, required = false) Integer attempt) {

        Long emailId = record.value();
        int currentAttempt = attempt != null ? attempt : 1;

        if (emailService.tryClaimForSending(emailId)) {
            log.info("Email #{} уже обрабатывается, пропускаем (попытка {})", emailId, currentAttempt);
            ack.acknowledge();
            return;
        }

        log.info("Попытка #{} отправки email #{}", currentAttempt, emailId);
        try {
            emailService.sendEmail(emailId);
            ack.acknowledge();
        } catch (Exception e) {
            log.warn("Ошибка на попытке #{} для email #{}: {}", currentAttempt, emailId, e.getMessage());
            throw e;
        }
    }

    @DltHandler
    public void handleDlt(
            ConsumerRecord<String, Long> record,
            @Header(KafkaHeaders.EXCEPTION_MESSAGE) String error,
            @Header(name = KafkaHeaders.DELIVERY_ATTEMPT, required = false) Integer attempt) {

        Long emailId = record.value();
        int totalAttempts = attempt != null ? attempt : 5;

        log.error("Email #{} попал в DLT после {} попыток. Ошибка: {}", emailId, totalAttempts, error);

        emailService.markAsFailed(emailId, error, totalAttempts, classifyError(error));
    }

    private FailType classifyError(String error) {
        if (error == null) return FailType.CODE_BUG;
        String lower = error.toLowerCase();
        if (lower.contains("authentication") || lower.contains("auth") || lower.contains("535")) {
            return FailType.AUTH;
        }
        if (lower.contains("connect") || lower.contains("timeout") || lower.contains("network")) {
            return FailType.NETWORK;
        }
        return FailType.CODE_BUG;
    }
}
