package ru.lum1nar.emailservice.exception;

import java.util.Map;

public class NotFoundException extends MailServiceException {

    public NotFoundException(ErrorCode errorCode, Map<String, Object> details) {
        super(errorCode, details);
    }
}
