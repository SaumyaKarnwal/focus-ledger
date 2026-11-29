-- Per-user feature flags and stopwatch cycles (docs/personal-features.md).

-- The owner adds a row with SQL in production. The app role can only read flags.
CREATE TABLE account.user_feature (
  user_id    uuid        NOT NULL REFERENCES account.app_user (id) ON DELETE CASCADE,
  feature    text        NOT NULL
                         CHECK (feature IN ('stopwatch', 'episodes', 'mobile', 'shortcut_token')),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, feature)
);
REVOKE INSERT, UPDATE ON account.user_feature FROM account_writer;

-- NULL means a stopwatch cycle. cycle_guard compares with IS DISTINCT FROM, so NULL stays fixed.
ALTER TABLE ledger.cycle ALTER COLUMN planned_minutes DROP NOT NULL;
