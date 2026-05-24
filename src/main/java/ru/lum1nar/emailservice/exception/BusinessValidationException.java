package ru.lum1nar.emailservice.exception;

import java.util.Map;

public class BusinessValidationException extends MailServiceException {

    public BusinessValidationException(ErrorCode errorCode, Map<String, Object> details) {
        super(errorCode, details);
    }

    public BusinessValidationException(ErrorCode errorCode) {
        super(errorCode);
    }
}
