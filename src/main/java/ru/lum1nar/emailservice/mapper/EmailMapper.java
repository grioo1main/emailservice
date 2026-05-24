package ru.lum1nar.emailservice.mapper;

import org.springframework.stereotype.Component;
import ru.lum1nar.emailservice.dto.EmailDtoResponse;
import ru.lum1nar.emailservice.entity.Email;

@Component
public class EmailMapper {

    public EmailDtoResponse toDto(Email email) {
        if (email == null) return null;

        return EmailDtoResponse.builder()
                .id(email.getId())
                .recipientEmail(email.getRecipientEmail())
                .subject(email.getSubject())
                .body(email.getBody())
                .status(email.getStatus())
                .createdAt(email.getCreatedAt())
                .sentAt(email.getSentAt())
                .priority(email.getPriority())
                .isHtml(email.getIsHtml())
                .attemptCount(email.getAttemptCount())
                .lastError(email.getLastError())
                .failType(email.getFailType())
                .build();
    }
}
