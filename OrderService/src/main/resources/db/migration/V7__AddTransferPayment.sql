-- Pago por transferencia: el administrador lo confirma al verlo en su banco.
ALTER TABLE orders
    ADD COLUMN payment_method VARCHAR(8) NOT NULL DEFAULT 'CASH' CHECK (payment_method IN ('CASH', 'TRANSFER')),
    ADD COLUMN payment_reported_at TIMESTAMPTZ,
    ADD COLUMN paid_at TIMESTAMPTZ,
    ADD COLUMN paid_amount NUMERIC(10,2),
    ADD COLUMN paid_by BIGINT,
    ADD COLUMN courier_settled_at TIMESTAMPTZ;

-- Cuándo se le depositó al local lo de un pedido pagado por transferencia.
ALTER TABLE stall_orders ADD COLUMN settled_at TIMESTAMPTZ;

-- Una sola cuenta para recibir pagos.
CREATE TABLE payment_account (
    id      SMALLINT PRIMARY KEY CHECK (id = 1),
    clabe   CHAR(18)     NOT NULL,
    bank    VARCHAR(60)  NOT NULL,
    holder  VARCHAR(120) NOT NULL
);

CREATE TABLE stall_fees (
    stall_id     BIGINT PRIMARY KEY,
    monthly_fee  NUMERIC(10,2) NOT NULL CHECK (monthly_fee >= 0)
);

CREATE TABLE fee_payments (
    stall_id  BIGINT        NOT NULL,
    month     CHAR(7)       NOT NULL,
    amount    NUMERIC(10,2) NOT NULL,
    paid_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    paid_by   BIGINT        NOT NULL,
    PRIMARY KEY (stall_id, month)
);
