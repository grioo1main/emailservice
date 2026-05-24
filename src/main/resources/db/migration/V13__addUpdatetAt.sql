ALTER TABLE emails 
ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;

UPDATE emails 
SET updated_at = created_at 
WHERE updated_at IS NULL;

ALTER TABLE emails 
ALTER COLUMN updated_at SET NOT NULL;

CREATE INDEX IF NOT EXISTS idx_emails_status_updated 
ON emails (status, updated_at);
