package ru.lum1nar.emailservice.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ru.lum1nar.emailservice.entity.Email;
import ru.lum1nar.emailservice.entity.EmailStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmailRepository extends JpaRepository<Email, Long> {

    List<Email> findByStatus(EmailStatus status);

    List<Email> findTop50ByStatusOrderByUpdatedAtAsc(EmailStatus status);

    List<Email> findByStatusAndUpdatedAtBefore(EmailStatus status, LocalDateTime threshold);

    List<Email> findTop100ByStatusOrderByCreatedAtAsc(EmailStatus emailStatus);

    List<Email> findByStatusInAndUpdatedAtBefore(List<EmailStatus> statuses, LocalDateTime threshold);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Email e WHERE e.id = :id")
    Optional<Email> findByIdWithLock(@Param("id") Long id);
}
