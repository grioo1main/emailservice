-- Создание таблицы refresh_token
CREATE TABLE refresh_token (
                               id BIGSERIAL PRIMARY KEY,
                               token UUID NOT NULL UNIQUE,
                               user_id BIGINT NOT NULL,
                               expiry_date TIMESTAMP NOT NULL,
                               created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                               refresh BOOLEAN
);

-- Индекс на token (уже есть через UNIQUE, но явно для ясности)
-- CREATE UNIQUE INDEX idx_refresh_token_token ON refresh_token(token);

-- Индекс на user_id для быстрого поиска всех токенов пользователя
CREATE INDEX idx_refresh_token_user_id ON refresh_token(user_id);

-- Индекс на expiry_date для быстрой очистки просроченных токенов
CREATE INDEX idx_refresh_token_expiry_date ON refresh_token(expiry_date);

-- Композитный индекс для поиска активных токенов конкретного пользователя
CREATE INDEX idx_refresh_token_user_expiry ON refresh_token(user_id, expiry_date);

-- Индекс на refresh (если это флаг revoked) для фильтрации активных токенов
CREATE INDEX idx_refresh_token_refresh ON refresh_token(refresh) WHERE refresh IS NOT NULL;

