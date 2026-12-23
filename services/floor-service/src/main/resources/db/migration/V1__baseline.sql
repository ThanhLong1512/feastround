-- Baseline of the floor schema. The schema and its roles are created by the database
-- set-up (deploy/local/postgres/init); business tables arrive with the first feature of the service.
COMMENT ON SCHEMA floor IS 'Owned by floor-service. Written by floor_migrator (Flyway), used by floor_app.';
