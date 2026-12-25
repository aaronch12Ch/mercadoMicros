ALTER TABLE orders ADD COLUMN code_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN code_blocked_until TIMESTAMPTZ;
-- Un repartidor lleva un solo pedido a la vez.
CREATE UNIQUE INDEX orders_active_courier ON orders (courier_id) WHERE status IN ('READY', 'PICKED_UP');
