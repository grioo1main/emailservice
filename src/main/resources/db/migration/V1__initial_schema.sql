-- CreateAuthProvider ENUM
CREATE TYPE auth_provider AS ENUM ('LOCAL', 'GOOGLE');

-- Create USERS table
CREATE TABLE users (
                       id BIGSERIAL PRIMARY KEY,
                       username VARCHAR(100) NOT NULL UNIQUE,
                       email VARCHAR(255) NOT NULL UNIQUE,
                       password_hash VARCHAR(255),
                       provider auth_provider NOT NULL DEFAULT 'LOCAL',
                       oauth_id VARCHAR(255),
                       is_email_verified BOOLEAN NOT NULL DEFAULT FALSE,
                       profile_picture_url VARCHAR(500),
                       refresh_token VARCHAR(1000),
                       access_token VARCHAR(1000),
                       token_expiry TIMESTAMP,
                       phone_number VARCHAR(20),
                       age INTEGER NOT NULL,
                       bio VARCHAR(500),
                       created_at TIMESTAMP NOT NULL,
                       CONSTRAINT age_check CHECK (age >= 14 AND age <= 300)

);

-- Create EMAILS table
CREATE TABLE emails (
                        id BIGSERIAL PRIMARY KEY,
                        sender_id BIGINT NOT NULL,
                        recipient_email VARCHAR(255) NOT NULL,
                        subject VARCHAR(255) NOT NULL,
                        body TEXT NOT NULL,
                        status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
                        is_html BOOLEAN NOT NULL DEFAULT FALSE,
                        scheduled_at TIMESTAMP,
                        reply_to VARCHAR(255),
                        created_at TIMESTAMP NOT NULL,
                        sent_at TIMESTAMP,
                        attempt_count INTEGER NOT NULL DEFAULT 0,
                        last_error VARCHAR(500),
                        priority INTEGER NOT NULL DEFAULT 5,
                        CONSTRAINT fk_emails_sender FOREIGN KEY (sender_id) REFERENCES users(id) ON DELETE CASCADE,
                        CONSTRAINT priority_check CHECK (priority >= 1 AND priority <= 10)
);

-- Create INDEXES для оптимизации
CREATE INDEX idx_users_email ON users(email);
CREATE INDEX idx_users_username ON users(username);
CREATE INDEX idx_emails_sender ON emails(sender_id);
CREATE INDEX idx_emails_status ON emails(status);
CREATE INDEX idx_emails_created_at ON emails(created_at);
CREATE INDEX idx_emails_recipient ON emails(recipient_email);
CREATE INDEX idx_emails_status_priority ON emails(status, priority);


