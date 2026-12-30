-- Cartas de autorización firmadas. Subir una nueva no borra las anteriores.
CREATE TABLE letters (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_type    VARCHAR(6)   NOT NULL CHECK (owner_type IN ('STALL', 'MARKET')),
    owner_id      BIGINT       NOT NULL,
    object_key    VARCHAR(200) NOT NULL,
    content_type  VARCHAR(40)  NOT NULL,
    signer        VARCHAR(120) NOT NULL,
    signed_on     DATE         NOT NULL,
    uploaded_by   BIGINT       NOT NULL,
    uploaded_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX letters_owner ON letters (owner_type, owner_id, id DESC);
