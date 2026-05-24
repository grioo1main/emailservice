package ru.lum1nar.emailservice.handler;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import ru.lum1nar.emailservice.dto.ErrorResponse;
import ru.lum1nar.emailservice.exception.ErrorCode;
import ru.lum1nar.emailservice.exception.MailServiceException;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MailServiceException.class)
    public ResponseEntity<ErrorResponse> handleMailServiceException(
            MailServiceException ex, HttpServletRequest request) {

        ErrorCode errorCode = ex.getErrorCode();

        if (errorCode.getHttpStatus() >= 500) {
            log.error("System error [{}] on [{} {}]: {}",
                    errorCode, request.getMethod(), request.getRequestURI(), ex.getMessage(), ex);
        } else {
            log.warn("Business error [{}] on [{} {}]: {} | details={}",
                    errorCode, request.getMethod(), request.getRequestURI(),
                    ex.getMessage(), ex.getDetails());
        }

        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(buildResponse(errorCode.name(), errorCode.getMessage(), ex.getDetails()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {

        Map<String, Object> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.merge(
                    fieldError.getField(),
                    fieldError.getDefaultMessage(),
                    (existing, newMsg) -> existing + "; " + newMsg);
        }

        log.warn("Validation failed on [{} {}]: {}",
                request.getMethod(), request.getRequestURI(), errors);

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(buildResponse(ErrorCode.VALIDATION_FAILED.name(),
                        ErrorCode.VALIDATION_FAILED.getMessage(), errors));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {

        log.warn("File size limit exceeded on [{} {}]", request.getMethod(), request.getRequestURI());

        return ResponseEntity
                .status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(buildResponse(
                        ErrorCode.FILE_TOO_LARGE.name(),
                        ErrorCode.FILE_TOO_LARGE.getMessage(),
                        Collections.emptyMap()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnknown(
            Exception ex, HttpServletRequest request) {

        log.error("Unhandled exception on [{} {}]: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage(), ex);

        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(buildResponse(
                        "INTERNAL_SERVER_ERROR",
                        "Произошла непредвиденная ошибка сервера",
                        Collections.emptyMap()));
    }

    private ErrorResponse buildResponse(String code, String message, Map<String, Object> details) {
        return ErrorResponse.builder()
                .timestamp(Instant.now())
                .code(code)
                .message(message)
                .details(details != null ? details : Collections.emptyMap())
                .build();
    }
}
