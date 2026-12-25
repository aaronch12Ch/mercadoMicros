CREATE TABLE audit_entries (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entity_type  VARCHAR(30)  NOT NULL,
    action       VARCHAR(40)  NOT NULL,
    entity_id    BIGINT       NOT NULL,
    stall_id     BIGINT,
    author_name  VARCHAR(120) NOT NULL,
    author_email VARCHAR(254) NOT NULL,
    author_role  VARCHAR(20)  NOT NULL,
    old_value    JSONB,
    new_value    JSONB,
    occurred_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX audit_entries_date ON audit_entries (occurred_at DESC, id DESC);
CREATE INDEX audit_entries_type ON audit_entries (entity_type, action);

-- El historial es de solo lectura, también para el usuario del propio servicio.
CREATE FUNCTION forbid_audit_changes() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'El historial no se puede modificar ni borrar';
END;
$$;

CREATE TRIGGER audit_entries_read_only BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_entries
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_audit_changes();

CREATE TABLE processed_events (
    event_id      UUID PRIMARY KEY,
    processed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
