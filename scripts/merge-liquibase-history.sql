-- One-time upgrade from the two service-specific histories. Stop both old
-- services and migration jobs first. Fresh databases use migrate.ps1 directly.
BEGIN;
LOCK TABLE identity.databasechangeloglock, chat.databasechangeloglock IN ACCESS EXCLUSIVE MODE;
DO $$
BEGIN
    IF EXISTS (SELECT FROM identity.databasechangeloglock WHERE locked)
       OR EXISTS (SELECT FROM chat.databasechangeloglock WHERE locked) THEN
        RAISE EXCEPTION 'A Liquibase migration is still locked';
    END IF;
END $$;

ALTER TABLE identity.databasechangelog SET SCHEMA public;
ALTER TABLE identity.databasechangeloglock SET SCHEMA public;
UPDATE chat.databasechangelog
SET orderexecuted = orderexecuted + (SELECT coalesce(max(orderexecuted), 0) FROM public.databasechangelog);
INSERT INTO public.databasechangelog
    (id, author, filename, dateexecuted, orderexecuted, exectype, md5sum, description,
     comments, tag, liquibase, contexts, labels, deployment_id)
SELECT id, author, filename, dateexecuted, orderexecuted, exectype, md5sum, description,
       comments, tag, liquibase, contexts, labels, deployment_id
FROM chat.databasechangelog;
DROP TABLE chat.databasechangelog, chat.databasechangeloglock;
COMMIT;
