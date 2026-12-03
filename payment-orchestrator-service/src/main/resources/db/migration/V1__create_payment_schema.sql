CREATE TABLE payment (
    id               UUID          PRIMARY KEY,
    idempotency_key  VARCHAR(64)   NOT NULL,
    debtor_iban      VARCHAR(34)   NOT NULL,
    creditor_iban    VARCHAR(34)   NOT NULL,
    amount           NUMERIC(19,2) NOT NULL,
    currency         VARCHAR(3)    NOT NULL,
    reference        VARCHAR(140),
    status           VARCHAR(16)   NOT NULL,
    failure_reason   VARCHAR(200),
    version          BIGINT        NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ   NOT NULL,
    updated_at       TIMESTAMPTZ   NOT NULL,
    -- Durable idempotency guarantee: still holds if Redis loses its state.
    CONSTRAINT uq_payment_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT ck_payment_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_payment_status CHECK (status IN ('PENDING', 'COMPLETED', 'REJECTED', 'FAILED', 'REVERSED'))
);

CREATE TABLE outbox_event (
    id              UUID          PRIMARY KEY,
    aggregate_id    UUID          NOT NULL,
    topic           VARCHAR(100)  NOT NULL,
    event_type      VARCHAR(100)  NOT NULL,
    payload         VARCHAR(8000) NOT NULL,
    correlation_id  VARCHAR(64),
    created_at      TIMESTAMPTZ   NOT NULL,
    published_at    TIMESTAMPTZ,
    attempts        INTEGER       NOT NULL DEFAULT 0,
    last_error      VARCHAR(500)
);

-- Partial index: the relay only ever scans the (small) unpublished tail.
CREATE INDEX idx_outbox_unpublished ON outbox_event (created_at, id) WHERE published_at IS NULL;
