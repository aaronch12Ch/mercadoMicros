CREATE TABLE users (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                VARCHAR(120) NOT NULL,
    email               VARCHAR(254) NOT NULL,
    phone               VARCHAR(20),
    password_hash       VARCHAR(100),
    enabled             BOOLEAN      NOT NULL DEFAULT FALSE,
    account_version     INTEGER      NOT NULL DEFAULT 1,
    link_hash           CHAR(64),
    link_expires_at     TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX users_email ON users (lower(email));
CREATE INDEX users_link_hash ON users (link_hash);

CREATE TABLE roles (
    id    SMALLINT PRIMARY KEY,
    name  VARCHAR(20) NOT NULL UNIQUE
);
INSERT INTO roles (id, name) VALUES (1, 'ADMIN'), (2, 'WORKER'), (3, 'COURIER'), (4, 'CLIENT');

CREATE TABLE user_roles (
    user_id  BIGINT   NOT NULL REFERENCES users ON DELETE CASCADE,
    role_id  SMALLINT NOT NULL REFERENCES roles,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE addresses (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users ON DELETE CASCADE,
    zone_id    BIGINT       NOT NULL,
    street     VARCHAR(255) NOT NULL,
    reference  VARCHAR(255)
);
CREATE INDEX addresses_user ON addresses (user_id);

CREATE TABLE outbox_events (
    event_id       UUID PRIMARY KEY,
    event_type     VARCHAR(60)  NOT NULL,
    version        BIGINT       NOT NULL,
    payload        JSONB        NOT NULL,
    occurred_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);
CREATE INDEX outbox_events_pending ON outbox_events (occurred_at) WHERE published_at IS NULL;
