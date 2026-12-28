-- El envío de la zona cubre los primeros kilómetros; cada uno de más se cobra aparte.
ALTER TABLE zones
    ADD COLUMN included_km NUMERIC(5,2) NOT NULL DEFAULT 2 CHECK (included_km >= 0),
    ADD COLUMN fee_per_km  NUMERIC(10,2) NOT NULL DEFAULT 7 CHECK (fee_per_km >= 0);

ALTER TABLE markets
    ADD COLUMN latitude  DOUBLE PRECISION CHECK (latitude BETWEEN -90 AND 90),
    ADD COLUMN longitude DOUBLE PRECISION CHECK (longitude BETWEEN -180 AND 180),
    ADD CONSTRAINT markets_location CHECK ((latitude IS NULL) = (longitude IS NULL));
