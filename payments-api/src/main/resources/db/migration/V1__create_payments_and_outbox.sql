CREATE TABLE payments
(
    id               UUID PRIMARY KEY,
    idempotency_key  VARCHAR(100)   NOT NULL,
    request_hash     VARCHAR(64)    NOT NULL,
    amount           NUMERIC(17, 2) NOT NULL CHECK (amount > 0),
    currency         VARCHAR(3)     NOT NULL,
    payer_id         VARCHAR(64)    NOT NULL,
    merchant_id      VARCHAR(64)    NOT NULL,
    description      VARCHAR(255),
    status           VARCHAR(20)    NOT NULL,
    rejection_reason VARCHAR(255),
    created_at       TIMESTAMPTZ    NOT NULL,
    updated_at       TIMESTAMPTZ    NOT NULL,
    version          BIGINT         NOT NULL DEFAULT 0,
    -- La restricción única es la que garantiza la idempotencia aun con requests concurrentes
    CONSTRAINT uk_payments_idempotency_key UNIQUE (idempotency_key)
);

CREATE TABLE outbox_events
(
    id             UUID PRIMARY KEY,
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   UUID         NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    topic          VARCHAR(100) NOT NULL,
    payload        TEXT         NOT NULL,
    traceparent    VARCHAR(55),
    created_at     TIMESTAMPTZ  NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INT          NOT NULL DEFAULT 0,
    last_error     VARCHAR(500)
);

-- Índice parcial: el relay sólo busca eventos pendientes, ordenados por antigüedad
CREATE INDEX idx_outbox_pending ON outbox_events (created_at) WHERE published_at IS NULL;
