package ru.lum1nar.emailservice.exception;

import lombok.Getter;

import java.util.Collections;
import java.util.Map;

@Getter
public abstract class MailServiceException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Map<String, Object> details;

    protected MailServiceException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
        this.details = Collections.emptyMap();
    }

    protected MailServiceException(ErrorCode errorCode, Map<String, Object> details) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
        this.details = Collections.unmodifiableMap(details);
    }

    protected MailServiceException(ErrorCode errorCode, Map<String, Object> details, Throwable cause) {
        super(errorCode.getMessage(), cause);
        this.errorCode = errorCode;
        this.details = details != null
                ? Collections.unmodifiableMap(details)
                : Collections.emptyMap();
    }
}
