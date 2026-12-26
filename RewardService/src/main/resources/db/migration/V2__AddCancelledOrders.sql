-- Evita apartar puntos para un pedido que ya se deshizo.
CREATE TABLE cancelled_orders (
    order_id  BIGINT PRIMARY KEY
);
