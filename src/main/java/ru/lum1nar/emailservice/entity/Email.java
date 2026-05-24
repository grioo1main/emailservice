package ru.lum1nar.emailservice.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "emails", indexes = {
        @Index(name = "idx_emails_status",          columnList = "status"),
        @Index(name = "idx_emails_created_at",      columnList = "created_at"),
        @Index(name = "idx_emails_recipient",       columnList = "recipient_email"),
        @Index(name = "idx_emails_status_priority", columnList = "status, priority"),
        @Index(name = "idx_emails_status_updated",  columnList = "status, updated_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Email {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @jakarta.validation.constraints.Email
    @NotBlank
    @Column(name = "recipient_email", nullable = false, length = 255)
    private String recipientEmail;

    @NotBlank
    @Size(max = 255)
    @Column(nullable = false, length = 255)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    @Builder.Default
    private EmailStatus status = EmailStatus.PENDING;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "attempt_count", nullable = false)
    @Builder.Default
    private Integer attemptCount = 0;

    @Size(max = 500)
    @Column(name = "last_error", length = 500)
    private String lastError;

    @Min(1)
    @Max(10)
    @Builder.Default
    @Column(nullable = false)
    private Integer priority = 5;

    @Column(name = "is_html", nullable = false)
    @Builder.Default
    private Boolean isHtml = false;

    @Column(name = "scheduled_at")
    private LocalDateTime scheduledAt;

    @Size(max = 255)
    @Column(name = "reply_to", length = 255)
    private String replyTo;

    @Column(name = "fail_type")
    @Enumerated(EnumType.STRING)
    private FailType failType;

    @OneToMany(mappedBy = "email", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<EmailAttachment> attachments = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (attemptCount == null) attemptCount = 0;
        if (priority == null) priority = 5;
        if (status == null) status = EmailStatus.PENDING;
        if (isHtml == null) isHtml = false;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
