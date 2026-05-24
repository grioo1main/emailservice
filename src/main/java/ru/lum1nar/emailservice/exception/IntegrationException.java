package ru.lum1nar.emailservice.exception;

import java.util.Map;

public class IntegrationException extends MailServiceException {

    public IntegrationException(ErrorCode errorCode, Map<String, Object> details, Throwable cause) {
        super(errorCode, details, cause);
    }
}
