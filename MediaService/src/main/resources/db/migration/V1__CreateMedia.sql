CREATE TABLE media_files (
    file_key      VARCHAR(100) PRIMARY KEY,
    content_type  VARCHAR(40)  NOT NULL,
    uploaded_by   BIGINT       NOT NULL,
    attached      BOOLEAN      NOT NULL DEFAULT FALSE,
    unused_since  TIMESTAMPTZ           DEFAULT now(),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX media_files_unused ON media_files (unused_since) WHERE NOT attached;

CREATE TABLE processed_events (
    event_id      UUID PRIMARY KEY,
    processed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
