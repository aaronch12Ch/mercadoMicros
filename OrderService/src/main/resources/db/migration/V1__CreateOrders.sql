CREATE TABLE orders (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    request_id       UUID          NOT NULL UNIQUE,
    client_id        BIGINT        NOT NULL,
    market_id        BIGINT        NOT NULL,
    courier_id       BIGINT,
    status           VARCHAR(12)   NOT NULL DEFAULT 'PLACED'
        CHECK (status IN ('PLACED', 'PREPARING', 'READY', 'PICKED_UP', 'DELIVERED', 'CANCELLED')),
    delivery_address VARCHAR(520)  NOT NULL,
    delivery_code    CHAR(4)       NOT NULL,
    delivery_fee     NUMERIC(10,2) NOT NULL CHECK (delivery_fee >= 0),
    discount         NUMERIC(10,2) NOT NULL DEFAULT 0 CHECK (discount >= 0),
    total            NUMERIC(10,2) NOT NULL CHECK (total >= 0),
    cancel_reason    VARCHAR(255),
    version          BIGINT        NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX orders_client ON orders (client_id, created_at DESC);

CREATE TABLE stall_orders (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id  BIGINT      NOT NULL REFERENCES orders,
    stall_id  BIGINT      NOT NULL,
    status    VARCHAR(12) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'READY', 'REJECTED')),
    UNIQUE (order_id, stall_id)
);
CREATE INDEX stall_orders_stall ON stall_orders (stall_id, status);

-- Copia nombre, calidad, unidad y precio del momento de la compra.
CREATE TABLE order_items (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stall_order_id    BIGINT        NOT NULL REFERENCES stall_orders,
    stall_product_id  BIGINT        NOT NULL,
    product_name      VARCHAR(120)  NOT NULL,
    quality           VARCHAR(10)   NOT NULL,
    unit              VARCHAR(10)   NOT NULL,
    unit_price        NUMERIC(10,2) NOT NULL CHECK (unit_price > 0),
    quantity          NUMERIC(8,3)  NOT NULL CHECK (quantity > 0)
);
CREATE INDEX order_items_stall_order ON order_items (stall_order_id);

CREATE TABLE outbox_events (
    event_id       UUID PRIMARY KEY,
    event_type     VARCHAR(60)  NOT NULL,
    version        BIGINT       NOT NULL,
    payload        JSONB        NOT NULL,
    occurred_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);
CREATE INDEX outbox_events_pending ON outbox_events (occurred_at) WHERE published_at IS NULL;
