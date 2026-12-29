-- Fotos de presentación para la portada: hasta 5 por mercado y 2 por local (image_url e image_url2).
ALTER TABLE markets ADD COLUMN photos TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE markets ADD CONSTRAINT markets_photos_max CHECK (cardinality(photos) <= 5);
ALTER TABLE stalls ADD COLUMN image_url2 VARCHAR(255);
