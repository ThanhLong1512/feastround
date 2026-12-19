-- Baseline of the booking schema. The schema and its roles are created by the database
-- set-up (deploy/local/postgres/init); business tables arrive with the reservation work (S8).
COMMENT ON SCHEMA booking IS 'Owned by booking-service. Written by booking_migrator (Flyway), used by booking_app.';
