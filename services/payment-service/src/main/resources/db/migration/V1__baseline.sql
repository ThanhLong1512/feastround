-- Baseline of the payment schema. The schema and its roles are created by the database
-- set-up (deploy/local/postgres/init); business tables arrive with the first feature of the service.
COMMENT ON SCHEMA payment IS 'Owned by payment-service. Written by payment_migrator (Flyway), used by payment_app.';
