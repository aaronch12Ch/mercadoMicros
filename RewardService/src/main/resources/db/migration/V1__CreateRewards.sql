CREATE TABLE reward_programs (
    stall_id         BIGINT PRIMARY KEY,
    pesos_per_point  NUMERIC(10,2) NOT NULL CHECK (pesos_per_point > 0),
    active           BOOLEAN       NOT NULL DEFAULT TRUE
);

CREATE TABLE rewards (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stall_id     BIGINT        NOT NULL REFERENCES reward_programs,
    name         VARCHAR(120)  NOT NULL,
    points_cost  INTEGER       NOT NULL CHECK (points_cost > 0),
    discount     NUMERIC(10,2) NOT NULL CHECK (discount > 0),
    active       BOOLEAN       NOT NULL DEFAULT TRUE
);

CREATE TABLE reward_accounts (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_id  BIGINT  NOT NULL,
    stall_id   BIGINT  NOT NULL REFERENCES reward_programs,
    balance    INTEGER NOT NULL DEFAULT 0 CHECK (balance >= 0),
    UNIQUE (client_id, stall_id)
);

CREATE TABLE reward_movements (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id  BIGINT      NOT NULL REFERENCES reward_accounts,
    order_id    BIGINT      NOT NULL,
    kind        VARCHAR(10) NOT NULL CHECK (kind IN ('EARNED', 'REDEEMED', 'RETURNED')),
    points      INTEGER     NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (account_id, order_id, kind)
);

CREATE TABLE processed_events (
    event_id      UUID PRIMARY KEY,
    processed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
