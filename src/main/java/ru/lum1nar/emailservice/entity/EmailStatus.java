package ru.lum1nar.emailservice.entity;

public enum EmailStatus {
    PENDING,
    SENDING,
    SENT,
    FAILED,
    CANCELLED,
    QUEUED,
    DLT
}
