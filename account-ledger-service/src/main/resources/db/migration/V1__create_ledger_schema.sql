CREATE TABLE account (
    id          UUID          PRIMARY KEY,
    iban        VARCHAR(34)   NOT NULL,
    owner_name  VARCHAR(140)  NOT NULL,
    currency    VARCHAR(3)    NOT NULL,
    balance     NUMERIC(19,2) NOT NULL DEFAULT 0,
    status      VARCHAR(16)   NOT NULL,
    version     BIGINT        NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL,
    updated_at  TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_account_iban UNIQUE (iban),
    -- Last line of defence: the database itself refuses an overdraft.
    CONSTRAINT ck_account_balance_non_negative CHECK (balance >= 0),
    CONSTRAINT ck_account_status CHECK (status IN ('ACTIVE', 'BLOCKED', 'CLOSED'))
);

CREATE TABLE transfer (
    payment_id      UUID          PRIMARY KEY,   -- supplied by the orchestrator => natural idempotency key
    debtor_iban     VARCHAR(34)   NOT NULL,
    creditor_iban   VARCHAR(34)   NOT NULL,
    amount          NUMERIC(19,2) NOT NULL,
    currency        VARCHAR(3)    NOT NULL,
    reference       VARCHAR(140),
    status          VARCHAR(16)   NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL,
    reversed_at     TIMESTAMPTZ,
    CONSTRAINT ck_transfer_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transfer_accounts_differ CHECK (debtor_iban <> creditor_iban),
    CONSTRAINT ck_transfer_status CHECK (status IN ('SETTLED', 'REVERSED'))
);

CREATE TABLE ledger_entry (
    id              UUID          PRIMARY KEY,
    account_id      UUID          NOT NULL REFERENCES account (id),
    transaction_id  UUID          NOT NULL,
    entry_type      VARCHAR(20)   NOT NULL,
    amount          NUMERIC(19,2) NOT NULL,
    balance_after   NUMERIC(19,2) NOT NULL,
    reference       VARCHAR(140),
    created_at      TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ck_ledger_entry_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_ledger_entry_type CHECK (entry_type IN
        ('DEBIT', 'CREDIT', 'DEPOSIT', 'REVERSAL_DEBIT', 'REVERSAL_CREDIT')),
    -- A transaction can touch an account at most once per entry type => no double posting.
    CONSTRAINT uq_ledger_entry_tx_account_type UNIQUE (transaction_id, account_id, entry_type)
);

CREATE INDEX idx_ledger_entry_account_created ON ledger_entry (account_id, created_at DESC, id DESC);
