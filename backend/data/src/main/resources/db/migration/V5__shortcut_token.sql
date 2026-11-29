-- The iOS Shortcut token (docs/personal-features.md, "Shortcut token"). The table keeps only the
-- SHA-256 of the token's secret part. A revoke sets revoked_at; nothing is deleted.

CREATE TABLE account.shortcut_token (
  user_id    uuid        NOT NULL REFERENCES account.app_user (id) ON DELETE CASCADE,
  id         uuid        NOT NULL DEFAULT gen_random_uuid(),
  request_id uuid        NOT NULL,
  token_hash bytea       NOT NULL CHECK (length(token_hash) = 32),
  created_at timestamptz NOT NULL DEFAULT now(),
  revoked_at timestamptz,
  PRIMARY KEY (user_id, id),
  UNIQUE (user_id, request_id)
);

CREATE UNIQUE INDEX shortcut_token_one_active ON account.shortcut_token (user_id)
  WHERE revoked_at IS NULL;
