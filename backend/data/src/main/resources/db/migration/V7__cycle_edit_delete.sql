-- Cycles can be edited and deleted (docs/schema.md, decision 3, changed on 2026-11-29).
-- A delete sets deleted_at and keeps the row: the app role still has no DELETE.

ALTER TABLE ledger.cycle ADD COLUMN deleted_at timestamptz;

DROP INDEX ledger.cycle_rollup;
CREATE INDEX cycle_rollup ON ledger.cycle (user_id, started_at)
  INCLUDE (node_id, mode, minutes, planned_minutes)
  WHERE minutes IS NOT NULL AND deleted_at IS NULL;

DROP INDEX ledger.cycle_one_running;
CREATE UNIQUE INDEX cycle_one_running ON ledger.cycle (user_id)
  WHERE minutes IS NULL AND deleted_at IS NULL;

-- The node, mode, start, and minutes can change. Logged minutes never go back to NULL, the planned
-- length never changes, and a deleted cycle never changes again.
CREATE OR REPLACE FUNCTION ledger.cycle_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (NEW.user_id, NEW.id, NEW.request_id, NEW.planned_minutes, NEW.created_at)
     IS DISTINCT FROM
     (OLD.user_id, OLD.id, OLD.request_id, OLD.planned_minutes, OLD.created_at) THEN
    RAISE EXCEPTION 'cycle % is immutable', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  IF OLD.minutes IS NOT NULL AND NEW.minutes IS NULL THEN
    RAISE EXCEPTION 'cycle % minutes cannot be cleared', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  IF OLD.deleted_at IS NOT NULL THEN
    RAISE EXCEPTION 'cycle % is deleted', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  NEW.updated_at := now();
  RETURN NEW;
END $$;
