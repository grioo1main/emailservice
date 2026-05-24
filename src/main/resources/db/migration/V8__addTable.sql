CREATE TABLE email_attachments (
    id BIGSERIAL PRIMARY KEY,
    email_id BIGINT NOT NULL,
    filename VARCHAR(255) NOT NULL,
    path VARCHAR(500) NOT NULL,
    content_type VARCHAR(100),
    size INTEGER NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    
    CONSTRAINT fk_attachment_email 
        FOREIGN KEY (email_id) 
        REFERENCES emails(id) 
        ON DELETE CASCADE
);

CREATE INDEX idx_attachments_email_id ON email_attachments(email_id);