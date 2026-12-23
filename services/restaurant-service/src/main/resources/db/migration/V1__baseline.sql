-- Baseline of the restaurant schema. The schema and its roles are created by the database
-- set-up (deploy/local/postgres/init); business tables arrive with the first feature of the service.
COMMENT ON SCHEMA restaurant IS 'Owned by restaurant-service. Written by restaurant_migrator (Flyway), used by restaurant_app.';
