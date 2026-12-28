-- El punto en el mapa es opcional: la dirección escrita sigue siendo la referencia.
ALTER TABLE orders
    ADD COLUMN delivery_latitude DOUBLE PRECISION CHECK (delivery_latitude BETWEEN -90 AND 90),
    ADD COLUMN delivery_longitude DOUBLE PRECISION CHECK (delivery_longitude BETWEEN -180 AND 180),
    ADD CONSTRAINT orders_delivery_point CHECK ((delivery_latitude IS NULL) = (delivery_longitude IS NULL));
