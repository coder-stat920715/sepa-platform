-- One database + role per microservice (database-per-service pattern).
CREATE ROLE ledger  WITH LOGIN PASSWORD 'ledger';
CREATE ROLE payment WITH LOGIN PASSWORD 'payment';
CREATE ROLE fraud   WITH LOGIN PASSWORD 'fraud';

CREATE DATABASE ledger   OWNER ledger;
CREATE DATABASE payments OWNER payment;
CREATE DATABASE fraud    OWNER fraud;
