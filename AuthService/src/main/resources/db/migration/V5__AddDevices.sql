-- Teléfonos (o navegadores) de cada cliente: como máximo dos. En uno ya confirmado no se pide código por 30 días.
CREATE TABLE devices (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash      VARCHAR(100) NOT NULL,
    name            VARCHAR(80)  NOT NULL,
    account_version INTEGER      NOT NULL,
    session_id      VARCHAR(40)  NOT NULL,
    verified_at     TIMESTAMPTZ  NOT NULL,
    last_used_at    TIMESTAMPTZ  NOT NULL,
    UNIQUE (user_id, token_hash)
);
