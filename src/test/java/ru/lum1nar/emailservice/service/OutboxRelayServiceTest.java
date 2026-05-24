package ru.lum1nar.emailservice.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ru.lum1nar.emailservice.entity.Email;
import ru.lum1nar.emailservice.entity.EmailStatus;
import ru.lum1nar.emailservice.repository.EmailRepository;
import ru.lum1nar.emailservice.service.kafka.KafkaProducer;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Юнит-тесты для {@link OutboxRelayService}.
 *
 * <p>Проверяют логику обработки Outbox и Recovery Job без реальной БД и Kafka.</p>
 */
@ExtendWith(MockitoExtension.class)
class OutboxRelayServiceTest {

    @Mock
    private EmailRepository emailRepository;

    @Mock
    private KafkaProducer kafkaProducer;

    @InjectMocks
    private OutboxRelayService outboxRelayService;

    /**
     * Если нет PENDING-писем, processOutbox должен ничего не делать
     * и не обращаться к KafkaProducer.
     */
    @Test
    @DisplayName("processOutbox — ничего не делает если очередь пуста")
    void processOutbox_noPendingEmails_doesNothing() {
        when(emailRepository.findTop50ByStatusOrderByUpdatedAtAsc(EmailStatus.PENDING))
                .thenReturn(Collections.emptyList());

        outboxRelayService.processOutbox();

        verifyNoInteractions(kafkaProducer);
        verify(emailRepository, never()).save(any());
    }

    /**
     * При наличии PENDING-писем processOutbox должен перевести их в QUEUED.
     */
    @Test
    @DisplayName("processOutbox — меняет статус PENDING → QUEUED для найденных писем")
    void processOutbox_hasPendingEmails_changesStatusToQueued() {
        Email email = buildEmail(1L, EmailStatus.PENDING);
        when(emailRepository.findTop50ByStatusOrderByUpdatedAtAsc(EmailStatus.PENDING))
                .thenReturn(List.of(email));
        when(emailRepository.save(any())).thenReturn(email);

        outboxRelayService.processOutbox();

        assertThat(email.getStatus()).isEqualTo(EmailStatus.QUEUED);
        verify(emailRepository).save(email);
    }

    /**
     * recoverStuckEmails при пустом результате не должен ничего сохранять.
     */
    @Test
    @DisplayName("recoverStuckEmails — ничего не делает если нет зависших писем")
    void recoverStuckEmails_noStuckEmails_doesNothing() {
        when(emailRepository.findByStatusInAndUpdatedAtBefore(any(), any()))
                .thenReturn(Collections.emptyList());

        outboxRelayService.recoverStuckEmails();

        verify(emailRepository, never()).saveAll(any());
    }

    /**
     * recoverStuckEmails должен перевести все зависшие письма обратно в PENDING.
     */
    @Test
    @DisplayName("recoverStuckEmails — переводит зависшие письма в PENDING")
    void recoverStuckEmails_hasStuckEmails_recoversAll() {
        Email stuck1 = buildEmail(2L, EmailStatus.SENDING);
        Email stuck2 = buildEmail(3L, EmailStatus.QUEUED);
        when(emailRepository.findByStatusInAndUpdatedAtBefore(any(), any()))
                .thenReturn(List.of(stuck1, stuck2));

        outboxRelayService.recoverStuckEmails();

        assertThat(stuck1.getStatus()).isEqualTo(EmailStatus.PENDING);
        assertThat(stuck2.getStatus()).isEqualTo(EmailStatus.PENDING);
        assertThat(stuck1.getLastError()).isNotBlank();
        verify(emailRepository).saveAll(List.of(stuck1, stuck2));
    }

    // ---- helpers ----

    private Email buildEmail(Long id, EmailStatus status) {
        return Email.builder()
                .id(id)
                .recipientEmail("test@test.com")
                .subject("Test")
                .body("Body")
                .status(status)
                .attemptCount(0)
                .updatedAt(LocalDateTime.now().minusMinutes(15))
                .build();
    }
}
