package ru.lum1nar.emailservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailRequest {

    @Email
    @NotBlank
    private String recipientEmail;

    @NotBlank
    @Size(max = 255)
    private String subject;

    @Size(max = 10000)
    private String body;

    private Boolean isHtml = false;

    private Integer priority = 5;

    private String replyTo;
}
