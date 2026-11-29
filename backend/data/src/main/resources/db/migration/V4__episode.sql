-- The emotion episode log (docs/personal-features.md, "Episodes"). Emotion data is personal data,
-- so it lives in the account schema.

CREATE TABLE account.episode (
  user_id    uuid        NOT NULL REFERENCES account.app_user (id) ON DELETE CASCADE,
  id         uuid        NOT NULL DEFAULT gen_random_uuid(),
  request_id uuid        NOT NULL,
  emotion    text        NOT NULL
                         CHECK (emotion IN ('overwhelmed', 'angry', 'sad', 'upset', 'hurt', 'anxious')),
  started_at timestamptz NOT NULL,
  ended_at   timestamptz CHECK (ended_at >= started_at),
  intensity  smallint    CHECK (intensity BETWEEN 1 AND 5),
  trigger    text        CHECK (trigger IN ('exclusion', 'criticism', 'approval', 'work_pressure', 'other')),
  helped     text        CHECK (length(helped) <= 1000),
  note       text        CHECK (length(note) <= 4000),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, id),
  UNIQUE (user_id, request_id)
);

CREATE INDEX episode_started ON account.episode (user_id, started_at);

CREATE UNIQUE INDEX episode_one_open ON account.episode (user_id) WHERE ended_at IS NULL;

-- The emotion and the start never change, and an episode ends once. The details can change.
CREATE FUNCTION ledger.episode_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (NEW.user_id, NEW.id, NEW.request_id, NEW.emotion, NEW.started_at, NEW.created_at)
     IS DISTINCT FROM
     (OLD.user_id, OLD.id, OLD.request_id, OLD.emotion, OLD.started_at, OLD.created_at) THEN
    RAISE EXCEPTION 'episode % is immutable', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  IF OLD.ended_at IS NOT NULL AND NEW.ended_at IS DISTINCT FROM OLD.ended_at THEN
    RAISE EXCEPTION 'episode % has already ended', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  NEW.updated_at := now();
  RETURN NEW;
END $$;

CREATE TRIGGER episode_guard BEFORE UPDATE ON account.episode
  FOR EACH ROW EXECUTE FUNCTION ledger.episode_guard();

-- The same rule as cycle_reject_delete: only the cascade from an account delete may remove a row.
CREATE FUNCTION ledger.episode_reject_delete() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF pg_trigger_depth() = 1 THEN
    RAISE EXCEPTION 'episode % cannot be deleted', OLD.id USING ERRCODE = 'check_violation';
  END IF;
  RETURN OLD;
END $$;

CREATE TRIGGER episode_reject_delete BEFORE DELETE ON account.episode
  FOR EACH ROW EXECUTE FUNCTION ledger.episode_reject_delete();
