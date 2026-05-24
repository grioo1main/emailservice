package ru.lum1nar.emailservice.dto;

import lombok.*;
import ru.lum1nar.emailservice.entity.EmailStatus;
import ru.lum1nar.emailservice.entity.FailType;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailDtoResponse {
    private Long id;
    private String recipientEmail;
    private String subject;
    private String body;
    private EmailStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime sentAt;
    private Integer priority;
    private Boolean isHtml;
    private Integer attemptCount;
    private String lastError;
    private FailType failType;
}
