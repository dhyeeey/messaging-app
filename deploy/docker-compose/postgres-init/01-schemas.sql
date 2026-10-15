-- Runs once on an empty data volume. Liquibase needs each schema to exist before it creates its tracking tables there.
CREATE SCHEMA IF NOT EXISTS identity;
CREATE SCHEMA IF NOT EXISTS chat;
