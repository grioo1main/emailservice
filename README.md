
# 📧 Email Service

> **Надёжный микросервис отправки email** с гарантией доставки через паттерн *Transactional Outbox*, Kafka-ретраями и хранением вложений в MinIO.

## Архитектура

```
HTTP Client
    │
    ▼
EmailController          ← REST API (multipart/form-data)
    │
    ▼
EmailService             ← Бизнес-логика: создание, отправка, retry
    │
    ├──► EmailRepository  ← JPA / PostgreSQL
    │
    └──► MinioStorageService ← S3-совместимое хранение вложений
    
OutboxRelayService       ← Планировщик: PENDING → QUEUED → Kafka
    │
    ▼
KafkaProducer ──────────► topic: email-send
                               │
                          KafkaConsumer
                               │
                          EmailService.sendEmail()
                               │
                     ┌─────────┴──────────┐
                   SENT                 retry-topic (×5)
                                            │
                                         DLT-topic
                                            │
                                    EmailService.markAsFailed()
```

### Ключевой паттерн: Transactional Outbox

Запись в Kafka происходит **только после коммита транзакции БД**. Это исключает ситуацию, когда письмо попало в очередь, но не сохранилось в базе (или наоборот). Механизм реализован через `TransactionSynchronizationManager.registerSynchronization`.

---

## Стек технологий

| Компонент | Технология |
|-----------|------------|
| Framework | Spring Boot 3.x |
| База данных | PostgreSQL + Spring Data JPA |
| Миграции | Flyway |
| Очередь | Apache Kafka + Spring Kafka |
| Хранилище вложений | MinIO (AWS S3 SDK v2) |
| SMTP | Spring JavaMailSender |
| Утилиты | Lombok, Jakarta Validation |
| Тесты | JUnit 5, Mockito, AssertJ |

---

## Возможности

- **Гарантированная доставка** — Transactional Outbox: письмо не потеряется при падении сервиса между записью в БД и публикацией в Kafka
- **Автоматические ретраи** — 5 попыток с экспоненциальным back-off (1s → 4s → 16s → 64s → 64s)
- **Dead Letter Topic** — письма, не доставленные после всех попыток, сохраняются в БД со статусом `DLT` и типом ошибки (`AUTH`, `NETWORK`, `CODE_BUG`)
- **Ручной retry** — API для повторной постановки DLT-письма в очередь
- **Вложения** — до 5 вложений суммарным объёмом до 25 МБ; файлы хранятся в MinIO
- **HTML и plain-text** — переключение через флаг `isHtml`
- **Приоритизация** — поле `priority` (1–10) позволяет расширить обработку по приоритету
- **Recovery Job** — каждую минуту возвращает "зависшие" письма (QUEUED/SENDING > 10 мин) в PENDING
- **Идемпотентность** — пессимистичная блокировка (`SELECT FOR UPDATE`) предотвращает двойную отправку
- **Классификация ошибок** — автоматическое определение причины сбоя (AUTH / NETWORK / CODE_BUG)
- **Структурированные ошибки** — единый формат ответа с кодом, сообщением и деталями

---
## 🗺️ Роадмап

- [ ]  Массовая рассылка: загружаешь одно письмо и CSV/Excel-файл со списком адресов; сервис валидирует список, ставит пачку в очередь и возвращает отчёт о доставке.
- [ ]  Переиспользуемые HTML-шаблоны с переменными ({{name}}, {{order_id}}): красивые письма без изменения кода.
- [ ]  Уведомления о статусе рассылки: мгновенные Telegram-уведомления об ошибках (DLT), а также отслеживание прогресса отправки и итоговый отчёт по завершении для клиента.
- [ ]  Метрики доставки (sent / failed / DLT), health-check'и PostgreSQL, Kafka и MinIO, наглядный дашборд состояния сервиса.
- [ ]  Запуск на любом ПК за 10 минут: шаблон .env, одна команда `docker compose up` и пошаговая инструкция в README.
---

## API

### POST `/api/emails/send`

Создаёт письмо и ставит его в очередь на отправку.

**Content-Type:** `multipart/form-data`

| Поле | Тип | Обязательно | Описание |
|------|-----|-------------|----------|
| `recipientEmail` | string | ✅ | Email получателя |
| `subject` | string (max 255) | ✅ | Тема письма |
| `body` | string (max 10000) | ⬜ | Тело письма |
| `isHtml` | boolean | ⬜ | HTML-форматирование (default: false) |
| `priority` | integer (1–10) | ⬜ | Приоритет (default: 5) |
| `replyTo` | string | ⬜ | Reply-To адрес |
| `file` | multipart[] | ⬜ | Вложения (макс. 5 МБ каждое) |

**Ответ `202 Accepted`:**
```json
{
  "id": 42,
  "status": "PENDING"
}
```

---

### GET `/api/emails/dlt`

Возвращает список писем, не доставленных после всех попыток.

**Ответ `200 OK`:**
```json
[
  {
    "id": 7,
    "recipientEmail": "user@example.com",
    "subject": "Важное уведомление",
    "status": "DLT",
    "attemptCount": 5,
    "lastError": "Authentication failed (535)",
    "failType": "AUTH",
    "createdAt": "2026-05-24T10:00:00",
    "sentAt": null
  }
]
```

---

### POST `/api/emails/retry/{id}`

Вручную перезапускает доставку письма из DLT.

**Ответ `202 Accepted`:**
```json
{
  "id": 7,
  "status": "PENDING"
}
```

---

### Формат ошибок

Все ошибки возвращаются в едином формате:

```json
{
  "timestamp": "2026-05-24T10:15:30Z",
  "code": "FILE_TOO_LARGE",
  "message": "Размер файла превышает допустимый лимит 5 МБ",
  "details": {
    "file": "report.pdf",
    "maxSize": "5MB"
  }
}
```

---

## Жизненный цикл письма

```
POST /send
    │
    ▼
PENDING ──(OutboxRelay, 3s)──► QUEUED ──(Kafka consumer)──► SENDING
                                                                │
                              ┌─────────────────────────────────┤
                              │                                 │
                           SENT ✅                    ошибка → retry
                                                          │
                                              исчерпаны попытки
                                                          │
                                                        DLT ❌
                                                          │
                                             POST /retry/{id}
                                                          │
                                                       PENDING 🔁
```

**Зависшие письма** (QUEUED или SENDING > 10 мин без движения) автоматически возвращаются в `PENDING` Recovery Job'ом.

---

## Преимущества

### Надёжность
- **At-least-once delivery** через Transactional Outbox + Kafka ретраи
- Идемпотентный потребитель с пессимистичной блокировкой исключает дублирование
- Recovery Job страхует от потери сообщений при падении Kafka-продюсера

### Устойчивость к сбоям
- Экспоненциальный back-off снижает нагрузку на SMTP при временных сбоях
- Автоматическая классификация ошибок (AUTH / NETWORK / CODE_BUG) упрощает диагностику
- DLT сохраняет письма вместо их потери, ручной retry не требует передеплоя

### Расширяемость
- Поле `priority` готово к реализации приоритетной обработки
- Поле `scheduledAt` предусмотрено для отложенной отправки
- Независимое хранилище вложений (MinIO) легко заменяется на любой S3-совместимый сервис

### Наблюдаемость
- Структурированные логи на каждом этапе с ID письма
- Единый формат HTTP-ошибок со стеком причин (`details`)
- Статус письма отражает его реальное состояние в каждый момент времени



## Структура проекта

```
src/
├── main/java/ru/lum1nar/emailservice/
│   ├── config/
│   │   ├── KafkaTopicConfig.java       # Объявление топиков Kafka
│   │   ├── S3Config.java               # Настройка S3/MinIO клиента
│   │   └── SchedulerConfig.java        # Включение @Scheduled
│   ├── controller/
│   │   └── EmailController.java        # REST API
│   ├── dto/                            # Request/Response объекты
│   ├── entity/
│   │   ├── Email.java                  # Основная сущность с аудитом
│   │   ├── EmailAttachment.java        # Вложения (1:N к Email)
│   │   ├── EmailStatus.java            # PENDING→QUEUED→SENDING→SENT/DLT
│   │   └── FailType.java               # AUTH / NETWORK / CODE_BUG
│   ├── exception/                      # Иерархия исключений + ErrorCode
│   ├── handler/
│   │   └── GlobalExceptionHandler.java # Централизованная обработка ошибок
│   ├── mapper/
│   │   └── EmailMapper.java            # Entity → DTO
│   ├── repository/
│   │   └── EmailRepository.java        # JPA + PESSIMISTIC_WRITE lock
│   └── service/
│       ├── EmailService.java           # Создание, отправка, DLT, retry
│       ├── MinioStorageService.java    # Upload/download вложений
│       ├── OutboxRelayService.java     # Outbox + Recovery планировщик
│       └── kafka/
│           ├── KafkaConsumer.java      # @RetryableTopic consumer
│           └── KafkaProducer.java      # Публикация ID в очередь
├── main/resources/
│   ├── application.properties
│   └── db/migration/                   # Flyway миграции V1–V13
└── test/java/ru/lum1nar/emailservice/
    ├── controller/EmailControllerTest.java
    ├── service/EmailServiceTest.java
    ├── service/OutboxRelayServiceTest.java
    └── service/kafka/KafkaConsumerTest.java
```
