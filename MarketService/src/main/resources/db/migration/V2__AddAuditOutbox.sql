CREATE TABLE audit_outbox (
    event_id      UUID PRIMARY KEY,
    routing_key   VARCHAR(80)  NOT NULL,
    payload       JSONB        NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at  TIMESTAMPTZ
);
CREATE INDEX audit_outbox_pending ON audit_outbox (created_at) WHERE published_at IS NULL;
