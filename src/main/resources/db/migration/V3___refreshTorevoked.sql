-- Переименование колонки refresh в revoked для соответствия логике отзыва токенов
ALTER TABLE refresh_token RENAME COLUMN refresh TO revoked;

-- Обновление индекса для новой колонки revoked
DROP INDEX IF EXISTS idx_refresh_token_refresh;
CREATE INDEX idx_refresh_token_revoked ON refresh_token(revoked) WHERE revoked IS NOT NULL;