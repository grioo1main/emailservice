# Email Service

Микросервис для асинхронной рассылки электронных писем с поддержкой вложений, retry-механизма и мониторинга доставки.

## Стек

| Компонент         | Технология                          |
|-------------------|-------------------------------------|
| Framework         | Spring Boot 4.0, Java 21            |
| База данных       | PostgreSQL 16 + Flyway              |
| ORM               | Spring Data JPA (Hibernate)         |
| Брокер сообщений  | Apache Kafka                        |
| Объектное хранилище | MinIO (S3-compatible API)         |
| SMTP              | Spring Mail (JavaMailSender)        |
| Сборка            | Gradle                              |

## Архитектура

```
Client
  │
  ▼  POST /api/emails/send
REST Controller
  │
  ▼  сохранение в БД (status=PENDING)
PostgreSQL
  │
  ▼  OutboxRelayService (каждые 3с)
Kafka: email-send
  │
  ▼  KafkaConsumer
SMTP Server ──► MinIO (скачать вложения)
```

### Transactional Outbox

Письмо сохраняется в PostgreSQL со статусом `PENDING`. `OutboxRelayService` каждые 3 секунды читает пачку писем, переводит их в `QUEUED` и **только после коммита транзакции** публикует ID в Kafka. Это исключает ситуацию «Kafka получила сообщение, но БД откатилась».

### Retry

Kafka автоматически повторяет неудачные отправки 5 раз с экспоненциальным back-off:
`1s → 4s → 16s → 64s → 64s`. После исчерпания попыток письмо переходит в статус `DLT`.

Некоторые ошибки (AuthenticationFailedException, FileNotFoundException) считаются неустранимыми — такие письма сразу уходят в DLT без ретраев.

### Recovery Job

Каждую минуту письма, зависшие в статусе `QUEUED` или `SENDING` дольше 10 минут, автоматически возвращаются в `PENDING`. Защищает от потери писем при аварийном завершении процесса.

### MinIO

Вложения писем хранятся в MinIO — S3-совместимом объектном хранилище. При создании письма файлы загружаются в бакет по ключу `emails/<UUID>_<имя_файла>`. При SMTP-отправке вложения скачиваются из MinIO непосредственно перед отправкой. Бакет создаётся автоматически при старте приложения, если его нет.

## Статусы письма

```
PENDING → QUEUED → SENDING → SENT
                       │
                    (ошибка)
                       │
                    PENDING (retry) ──► ... ──► DLT
```

| Статус    | Описание                                            |
|-----------|-----------------------------------------------------|
| PENDING   | Создано, ожидает постановки в Kafka                 |
| QUEUED    | ID отправлен в Kafka, ждёт consumer'а               |
| SENDING   | Consumer захватил письмо, выполняется SMTP-отправка  |
| SENT      | Успешно отправлено                                  |
| DLT       | Dead Letter — все попытки исчерпаны                 |
| FAILED    | Зарезервирован для ручной отмены через API          |
| CANCELLED | Отменено вручную                                    |

## API

### POST `/api/emails/send`

Поставить письмо в очередь. Принимает `multipart/form-data`.

**Параметры:**

| Поле           | Тип     | Обязательный | Ограничения                 |
|----------------|---------|--------------|-----------------------------|
| recipientEmail | String  | ✅           | Валидный email              |
| subject        | String  | ✅           | Макс. 255 символов          |
| body           | String  | ❌           | Макс. 10 000 символов       |
| isHtml         | Boolean | ❌           | По умолчанию `false`        |
| priority       | Integer | ❌           | 1–10, по умолчанию `5`      |
| replyTo        | String  | ❌           | Адрес для ответа            |
| file           | File[]  | ❌           | Вложения, макс. **5 МБ**/файл |

**Ответ `202 Accepted`:**
```json
{
  "id": 42,
  "status": "PENDING"
}
```

---

### GET `/api/emails/dlt`

Получить список писем в Dead Letter (все попытки исчерпаны).

**Ответ `200 OK`:**
```json
[
  {
    "id": 7,
    "recipientEmail": "user@example.com",
    "subject": "Test",
    "status": "DLT",
    "attemptCount": 5,
    "lastError": "Connection refused",
    "failType": "NETWORK",
    "createdAt": "2025-01-15T12:00:00"
  }
]
```

---

### POST `/api/emails/retry/{id}`

Поставить письмо на повторную отправку. Сбрасывает счётчик попыток, работает для любого статуса.

**Ответ `202 Accepted`:**
```json
{
  "id": 7,
  "status": "PENDING"
}
```

---

### GET `/actuator/health`

Healthcheck через Spring Actuator.

## Запуск

### Инфраструктура (Docker Compose)

```yaml
services:
  postgres:
    image: postgres:16
    environment:
      POSTGRES_DB: EmailDB
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: 1234567890
    ports:
      - "5433:5432"

  kafka:
    image: confluentinc/cp-kafka:7.6.0
    environment:
      KAFKA_BROKER_ID: 1
      KAFKA_ZOOKEEPER_CONNECT: zookeeper:2181
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
    ports:
      - "9092:9092"
    depends_on:
      - zookeeper

  zookeeper:
    image: confluentinc/cp-zookeeper:7.6.0
    environment:
      ZOOKEEPER_CLIENT_PORT: 2181

  minio:
    image: minio/minio
    command: server /data --console-address ":9001"
    environment:
      MINIO_ROOT_USER: minioadmin
      MINIO_ROOT_PASSWORD: minioadmin
    ports:
      - "9000:9000"
      - "9001:9001"

  mailhog:
    image: mailhog/mailhog
    ports:
      - "1025:1025"   # SMTP
      - "8025:8025"   # Web UI
```

### Переменные окружения

| Переменная      | По умолчанию          | Описание                |
|-----------------|-----------------------|-------------------------|
| DB_USERNAME     | postgres              | Пользователь PostgreSQL |
| DB_PASSWORD     | 1234567890            | Пароль PostgreSQL       |
| KAFKA_BOOTSTRAP | localhost:9092        | Kafka bootstrap servers |
| SMTP_HOST       | localhost             | SMTP-сервер             |
| SMTP_PORT       | 1025                  | SMTP-порт               |
| SMTP_USERNAME   | no-reply@luminar.ru   | Адрес отправителя       |
| SMTP_PASSWORD   | (пусто)               | Пароль SMTP             |
| S3_ENDPOINT     | http://localhost:9000 | MinIO endpoint          |
| S3_ACCESS_KEY   | minioadmin            | MinIO access key        |
| S3_SECRET_KEY   | minioadmin            | MinIO secret key        |
| S3_BUCKET       | email-attachments     | Бакет для вложений      |

### Сборка и запуск

```bash
# Запуск в dev-режиме
./gradlew bootRun

# Сборка и запуск jar
./gradlew build
java -jar build/libs/emailservice-0.0.1-SNAPSHOT.jar
```

### Тесты

```bash
./gradlew test
```

## Структура проекта

```
src/main/java/ru/lum1nar/emailservice/
├── controller/         # REST-контроллеры
├── service/            # Бизнес-логика
│   └── kafka/          # Kafka producer/consumer
├── entity/             # JPA-сущности
├── dto/                # Request/Response объекты
├── mapper/             # Entity → DTO
├── repository/         # Spring Data репозитории
├── config/             # Конфигурации (Kafka, S3, Scheduler)
├── exception/          # Иерархия исключений + ErrorCode
└── handler/            # GlobalExceptionHandler

src/main/resources/
├── application.properties
└── db/migration/       # Flyway SQL-миграции
```

---

## Известные ограничения и план улучшений

### Текущие ограничения

- **Нет аутентификации** — API полностью открыт, любой может поставить письмо в очередь или посмотреть DLT.
- **Нет API-документации** — эндпоинты не задокументированы в машиночитаемом формате, что усложняет интеграцию.
- **Нет лимита на количество вложений** — клиент может прислать произвольное количество файлов в одном запросе.
- **Нет метрик** — невозможно отследить размер очереди, процент успешных отправок и latency без ручного парсинга логов.

### План улучшений

1. **API-документация (Swagger/OpenAPI)** — подключить SpringDoc OpenAPI, добавить аннотации `@Operation`, `@ApiResponse` на контроллер. Дать возможность тестировать API через Swagger UI без Postman.

2. **Аутентификация и авторизация** — добавить Spring Security с JWT-токенами. Разграничить роли: `SENDER` (отправка писем) и `ADMIN` (просмотр DLT, ручной retry).

3. **Метрики и мониторинг** — интегрировать Micrometer с экспортом в Prometheus. Добавить кастомные счётчики: `emails.sent.total`, `emails.failed.total`, `outbox.queue.size`. Настроить дашборд в Grafana.

4. **Ограничение количества вложений и улучшение валидации** — добавить максимальное количество файлов на письмо (например, 5), валидацию MIME-типов (разрешённые расширения), суммарный лимит размера всех вложений.
#   e m a i l s e r v i c e  
 