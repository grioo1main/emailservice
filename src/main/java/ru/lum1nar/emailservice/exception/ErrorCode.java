package ru.lum1nar.emailservice.exception;

import lombok.Getter;

@Getter
public enum ErrorCode {

    VALIDATION_FAILED(400, "Ошибка проверки данных"),
    BUSINESS_RULE_VIOLATED(400, "Нарушено бизнес-правило"),
    FILE_TOO_LARGE(400, "Размер файла превышает допустимый лимит 5 МБ"),

    EMAIL_NOT_FOUND(404, "Письмо не найдено"),

    SMTP_ERROR(500, "Ошибка отправки письма через почтовый сервер"),
    KAFKA_ERROR(500, "Ошибка публикации задачи в очередь"),
    TEMPLATE_ERROR(500, "Ошибка обработки шаблона письма");

    private final int httpStatus;
    private final String message;

    ErrorCode(int httpStatus, String message) {
        this.httpStatus = httpStatus;
        this.message = message;
    }
}
