-- 1. Создаем индекс
CREATE INDEX idx_email_pending ON emails (status) WHERE status = 'PENDING';

-- 2. Добавляем колонку (если ее нет) или меняем (если она была)
-- Судя по твоей ошибке, её нужно именно ДОБАВИТЬ:
ALTER TABLE emails ADD COLUMN fail_type VARCHAR(255);