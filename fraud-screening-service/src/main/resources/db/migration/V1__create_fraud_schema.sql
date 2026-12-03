CREATE TABLE screening_decision (
    payment_id    UUID          PRIMARY KEY,   -- one decision per payment: doubles as the consumer's inbox / dedupe table
    decision      VARCHAR(16)   NOT NULL,
    reason_codes  VARCHAR(200),
    reason_detail VARCHAR(500),
    screened_at   TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ck_screening_decision CHECK (decision IN ('APPROVED', 'REJECTED'))
);

CREATE TABLE sanctioned_iban (
    iban       VARCHAR(34)   PRIMARY KEY,
    reason     VARCHAR(200)  NOT NULL,
    listed_at  TIMESTAMPTZ   NOT NULL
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

CREATE INDEX idx_outbox_unpublished ON outbox_event (created_at, id) WHERE published_at IS NULL;
