-- Local development data only (profile "local").
INSERT INTO account (id, iban, owner_name, currency, balance, status, version, created_at, updated_at) VALUES
  (gen_random_uuid(), 'NL91ABNA0417164300',     'Demo Alice', 'EUR', 25000.00, 'ACTIVE', 0, now(), now()),
  (gen_random_uuid(), 'DE89370400440532013000', 'Demo Bob',   'EUR',   500.00, 'ACTIVE', 0, now(), now()),
  (gen_random_uuid(), 'GB82WEST12345698765432', 'Demo Carol', 'EUR',    50.00, 'ACTIVE', 0, now(), now());

INSERT INTO ledger_entry (id, account_id, transaction_id, entry_type, amount, balance_after, reference, created_at)
SELECT gen_random_uuid(), id, gen_random_uuid(), 'DEPOSIT', balance, balance, 'Opening balance (seed)', now()
FROM account
WHERE balance > 0;
