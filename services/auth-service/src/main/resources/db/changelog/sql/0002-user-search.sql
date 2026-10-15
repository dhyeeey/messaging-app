--liquibase formatted sql

--changeset messaging:identity-0002-pg-trgm
--comment: Trigram matching for people search (D56). pg_trgm is a trusted extension: the database owner may create it.
CREATE EXTENSION IF NOT EXISTS pg_trgm SCHEMA identity;
--rollback DROP EXTENSION IF EXISTS pg_trgm;

--changeset messaging:identity-0002-user-search-indexes runInTransaction:false
--comment: Serve "contains" search on username and display name (LIKE '%q%') without scanning identity.users.
CREATE INDEX CONCURRENTLY IF NOT EXISTS users_username_trgm_idx
    ON identity.users USING gin (username identity.gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS users_display_name_trgm_idx
    ON identity.users USING gin (lower(display_name) identity.gin_trgm_ops);
--rollback DROP INDEX CONCURRENTLY IF EXISTS identity.users_display_name_trgm_idx;
--rollback DROP INDEX CONCURRENTLY IF EXISTS identity.users_username_trgm_idx;
