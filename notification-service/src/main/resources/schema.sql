CREATE TABLE IF NOT EXISTS credit_notification (
    event_id UUID PRIMARY KEY,
    reference UUID NOT NULL,
    client_subject VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL,
    decided_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_notification_client
    ON credit_notification (client_subject, decided_at);
