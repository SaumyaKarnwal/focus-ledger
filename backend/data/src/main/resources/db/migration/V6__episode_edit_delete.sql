-- Episodes can be edited and deleted (docs/personal-features.md, "Edit and delete").
-- A delete sets deleted_at and keeps the row: the app role still has no DELETE.

ALTER TABLE account.episode ADD COLUMN deleted_at timestamptz;

DROP INDEX account.episode_one_open;
CREATE UNIQUE INDEX episode_one_open ON account.episode (user_id)
  WHERE ended_at IS NULL AND deleted_at IS NULL;

-- The emotion, the start, and the end can change. An end is never cleared, and a delete is final.
CREATE OR REPLACE FUNCTION ledger.episode_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (NEW.user_id, NEW.id, NEW.request_id, NEW.created_at)
     IS DISTINCT FROM
     (OLD.user_id, OLD.id, OLD.request_id, OLD.created_at) THEN
    RAISE EXCEPTION 'episode % is immutable', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  IF OLD.ended_at IS NOT NULL AND NEW.ended_at IS NULL THEN
    RAISE EXCEPTION 'episode % has already ended', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  IF OLD.deleted_at IS NOT NULL THEN
    RAISE EXCEPTION 'episode % is deleted', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  NEW.updated_at := now();
  RETURN NEW;
END $$;
