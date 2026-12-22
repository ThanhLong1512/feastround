-- Baseline of the notification schema. The schema and its roles are created by the database
-- set-up (deploy/local/postgres/init); business tables arrive with the first feature of the service.
COMMENT ON SCHEMA notification IS 'Owned by notification-service. Written by notification_migrator (Flyway), used by notification_app.';
