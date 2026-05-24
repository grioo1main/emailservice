package ru.lum1nar.emailservice.dto;

import jakarta.validation.constraints.*;
import lombok.Getter;

@Getter
public class EmailDtoCreate {

    @NotBlank
    @Email
    @Size(max = 255)
    private String recipientEmail;

    @NotBlank
    @Size(max = 255)
    private String subject;

    @NotBlank
    private String body;

    @Min(1)
    @Max(10)
    private Integer priority = 5;

    private Boolean isHtml = false;
}
