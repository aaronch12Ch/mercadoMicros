-- Prueba de que alguien aceptó el aviso de privacidad y los términos: quién, qué versión, cuándo y desde dónde.
-- Solo se agregan filas. No referencia a users para que la prueba siga aunque la cuenta se borre.
CREATE TABLE consents (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    email        VARCHAR(254) NOT NULL,
    version      VARCHAR(20)  NOT NULL,
    ip           VARCHAR(45)  NOT NULL,
    accepted_at  TIMESTAMPTZ  NOT NULL,
    archived_at  TIMESTAMPTZ
);
CREATE INDEX consents_user ON consents (user_id);
CREATE INDEX consents_pending ON consents (id) WHERE archived_at IS NULL;
