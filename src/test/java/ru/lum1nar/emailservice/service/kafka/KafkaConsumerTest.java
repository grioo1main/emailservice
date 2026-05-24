package ru.lum1nar.emailservice.service.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;
import ru.lum1nar.emailservice.entity.FailType;
import ru.lum1nar.emailservice.exception.IntegrationException;
import ru.lum1nar.emailservice.service.EmailService;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Юнит-тесты для {@link KafkaConsumer}.
 *
 * <p>Проверяют поведение consumer'а при различных сценариях:
 * идемпотентность, успешная отправка, ошибка (re-throw для retry), DLT.</p>
 */
@ExtendWith(MockitoExtension.class)
class KafkaConsumerTest {

    @Mock
    private EmailService emailService;

    @Mock
    private Acknowledgment ack;

    @InjectMocks
    private KafkaConsumer kafkaConsumer;

    /**
     * Если письмо уже отправлено (tryClaimForSending вернул true),
     * consumer должен подтвердить сообщение и не вызывать sendEmail.
     */
    @Test
    @DisplayName("onMessage — пропускает уже обработанное письмо")
    void onMessage_alreadyProcessed_acknowledgesAndSkips() {
        ConsumerRecord<String, Long> record = new ConsumerRecord<>("email-send", 0, 0, "1", 1L);
        when(emailService.tryClaimForSending(1L)).thenReturn(true);

        kafkaConsumer.onMessage(record, ack, 1);

        verify(ack).acknowledge();
        verify(emailService, never()).sendEmail(anyLong());
    }

    /**
     * При успешной отправке consumer должен подтвердить сообщение.
     */
    @Test
    @DisplayName("onMessage — подтверждает сообщение при успешной отправке")
    void onMessage_success_acknowledges() {
        ConsumerRecord<String, Long> record = new ConsumerRecord<>("email-send", 0, 0, "1", 1L);
        when(emailService.tryClaimForSending(1L)).thenReturn(false);
        doNothing().when(emailService).sendEmail(1L);

        kafkaConsumer.onMessage(record, ack, 1);

        verify(ack).acknowledge();
    }

    /**
     * При ошибке отправки consumer должен пробросить исключение
     * (чтобы Kafka сделал retry), и НЕ подтверждать сообщение.
     */
    @Test
    @DisplayName("onMessage — пробрасывает исключение для Kafka retry")
    void onMessage_sendFails_rethrowsException() {
        ConsumerRecord<String, Long> record = new ConsumerRecord<>("email-send", 0, 0, "1", 1L);
        when(emailService.tryClaimForSending(1L)).thenReturn(false);
        doThrow(new RuntimeException("SMTP down")).when(emailService).sendEmail(1L);

        assertThatThrownBy(() -> kafkaConsumer.onMessage(record, ack, 1))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("SMTP down");

        verify(ack, never()).acknowledge();
    }

    /**
     * Если attempt == null (первая попытка без заголовка),
     * consumer должен использовать 1 и не упасть.
     */
    @Test
    @DisplayName("onMessage — корректно обрабатывает null attempt (первая попытка)")
    void onMessage_nullAttempt_usesDefaultOne() {
        ConsumerRecord<String, Long> record = new ConsumerRecord<>("email-send", 0, 0, "2", 2L);
        when(emailService.tryClaimForSending(2L)).thenReturn(false);
        doNothing().when(emailService).sendEmail(2L);

        assertThatNoException().isThrownBy(() -> kafkaConsumer.onMessage(record, ack, null));
        verify(ack).acknowledge();
    }

    /**
     * DLT-обработчик должен вызывать markAsFailed с правильно определённым FailType.
     * Ошибка "Connection refused" → FailType.NETWORK.
     */
    @Test
    @DisplayName("handleDlt — определяет FailType.NETWORK по тексту ошибки")
    void handleDlt_networkError_classifiesAsNetwork() {
        ConsumerRecord<String, Long> record = new ConsumerRecord<>("email-send-dlt", 0, 0, "5", 5L);

        kafkaConsumer.handleDlt(record, "Connection timeout: network unreachable", 5);

        verify(emailService).markAsFailed(5L, "Connection timeout: network unreachable", 5, FailType.NETWORK);
    }

    /**
     * DLT-обработчик: ошибка аутентификации → FailType.AUTH.
     */
    @Test
    @DisplayName("handleDlt — определяет FailType.AUTH по тексту ошибки")
    void handleDlt_authError_classifiesAsAuth() {
        ConsumerRecord<String, Long> record = new ConsumerRecord<>("email-send-dlt", 0, 0, "6", 6L);

        kafkaConsumer.handleDlt(record, "535 Authentication failed", 3);

        verify(emailService).markAsFailed(6L, "535 Authentication failed", 3, FailType.AUTH);
    }

    /**
     * DLT-обработчик: неизвестная ошибка → FailType.CODE_BUG.
     */
    @Test
    @DisplayName("handleDlt — неизвестная ошибка классифицируется как CODE_BUG")
    void handleDlt_unknownError_classifiesAsCodeBug() {
        ConsumerRecord<String, Long> record = new ConsumerRecord<>("email-send-dlt", 0, 0, "7", 7L);

        kafkaConsumer.handleDlt(record, "NullPointerException at EmailService.java:55", 5);

        verify(emailService).markAsFailed(7L, "NullPointerException at EmailService.java:55", 5, FailType.CODE_BUG);
    }
}
