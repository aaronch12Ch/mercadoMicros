CREATE TABLE zones (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          VARCHAR(100)  NOT NULL UNIQUE,
    delivery_fee  NUMERIC(10,2) NOT NULL CHECK (delivery_fee >= 0)
);

CREATE TABLE markets (
    id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    zone_id  BIGINT       NOT NULL REFERENCES zones,
    name     VARCHAR(150) NOT NULL,
    address  VARCHAR(255) NOT NULL,
    UNIQUE (zone_id, name)
);

CREATE TABLE stalls (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    market_id  BIGINT       NOT NULL REFERENCES markets,
    name       VARCHAR(150) NOT NULL,
    number     VARCHAR(20)  NOT NULL,
    image_url  VARCHAR(255),
    open       BOOLEAN      NOT NULL DEFAULT FALSE,
    version    BIGINT       NOT NULL DEFAULT 0,
    UNIQUE (market_id, number)
);

-- user_id viene de AuthService. UNIQUE: un trabajador atiende un solo local.
CREATE TABLE stall_members (
    stall_id  BIGINT NOT NULL REFERENCES stalls ON DELETE CASCADE,
    user_id   BIGINT NOT NULL UNIQUE,
    PRIMARY KEY (stall_id, user_id)
);

CREATE TABLE outbox_events (
    event_id       UUID PRIMARY KEY,
    event_type     VARCHAR(60)  NOT NULL,
    version        BIGINT       NOT NULL,
    payload        JSONB        NOT NULL,
    occurred_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);
CREATE INDEX outbox_events_pending ON outbox_events (occurred_at) WHERE published_at IS NULL;
