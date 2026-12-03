-- Demo data only. A real deployment syncs the EU consolidated sanctions list into this table.
INSERT INTO sanctioned_iban (iban, reason, listed_at) VALUES
  ('NL02ABNA0123456789', 'Demo: sanctioned entity', now()),
  ('DE02120300000000202051', 'Demo: sanctioned entity', now());
