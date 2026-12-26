CREATE TABLE categories (
    id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name  VARCHAR(80) NOT NULL UNIQUE
);

CREATE TABLE products (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category_id  BIGINT       NOT NULL REFERENCES categories,
    name         VARCHAR(120) NOT NULL UNIQUE,
    unit         VARCHAR(10)  NOT NULL CHECK (unit IN ('KILOGRAM', 'PIECE')),
    image_url    VARCHAR(255)
);

-- stall_id viene de MarketService.
CREATE TABLE stall_products (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stall_id    BIGINT        NOT NULL,
    product_id  BIGINT        NOT NULL REFERENCES products,
    quality     VARCHAR(10)   NOT NULL CHECK (quality IN ('FIRST', 'SECOND')),
    price       NUMERIC(10,2) NOT NULL CHECK (price > 0),
    available   BOOLEAN       NOT NULL DEFAULT TRUE,
    version     BIGINT        NOT NULL DEFAULT 0,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (stall_id, product_id, quality)
);
CREATE INDEX stall_products_product ON stall_products (product_id);

CREATE TABLE outbox_events (
    event_id       UUID PRIMARY KEY,
    event_type     VARCHAR(60)  NOT NULL,
    version        BIGINT       NOT NULL,
    payload        JSONB        NOT NULL,
    occurred_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);
CREATE INDEX outbox_events_pending ON outbox_events (occurred_at) WHERE published_at IS NULL;
