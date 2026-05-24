package ru.lum1nar.emailservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import ru.lum1nar.emailservice.entity.EmailStatus;

@Getter
@AllArgsConstructor
public class EmailSendResponse {
    private final Long id;
    private final EmailStatus status;
}
