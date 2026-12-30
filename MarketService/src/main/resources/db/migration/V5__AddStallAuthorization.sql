-- Los locales que ya existían se siguen mostrando; los nuevos esperan su carta.
ALTER TABLE stalls ADD COLUMN authorized BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE stalls ALTER COLUMN authorized SET DEFAULT FALSE;
