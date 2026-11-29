# Focus Ledger — Personal Features Behind Flags (v1)

Status: built (PRs #286–#291). The source is the brief `drafts/2026-11-29_personal-features-brief.md`. The owner approved additive proto changes for this work on 2026-11-29.

The owner uses the app to log self-directed time and emotional episodes. A weekly review in an agent reads the data through MCP. Four features add this. Each feature has a per-user flag, and the flags are on only for the owner's account.

## Decisions

| # | Decision | Status |
|---|---|---|
| 1 | One codebase, one database. A per-user flag gates each new feature. | Agreed (brief) |
| 2 | A flag is a row in `account.user_feature`. The app role can only read it. The owner adds a row with SQL in production. No migration and no config holds an email. | Agreed (brief) |
| 3 | Proto changes are additive only: new fields, messages, enums, and RPCs. No existing field changes or gets a new number. | Agreed (owner) |
| 4 | A stopwatch cycle stores `planned_minutes = NULL`. The wire sends `planned_minutes = 0`. No proto field changes for the stopwatch. | Agreed |
| 5 | Pause stays in the browser for every cycle, as today. MCP has no pause tool. | Agreed (owner) |
| 6 | Episodes live in a new table `account.episode`. Emotion data is personal data, so it is in the `account` schema. | Agreed |
| 7 | The Shortcut uses a narrow token that can only start and end episodes. `mcp.md` decision 4 (no personal access tokens) stays true for MCP. | Agreed (owner left the choice to design) |
| 8 | The iPhone app is an installable web app (PWA) and an iOS Shortcut on Back Tap. There is no native app. | Agreed (brief) |
| 9 | The owner's tags are node paths. There is no tag table. | Agreed |

## Flags

| Flag | Gates |
|---|---|
| `stopwatch` | Starting a stopwatch cycle (web, MCP). |
| `episodes` | The episode RPCs, the Episodes screen, and the episode MCP tools. |
| `mobile` | The quick-start strip and the phone tab bar. |
| `shortcut_token` | The shortcut token RPCs, the setup screen, and the Shortcut endpoint. The endpoint also needs `episodes`. |

### Storage

```sql
CREATE TABLE account.user_feature (
  user_id    uuid        NOT NULL REFERENCES account.app_user (id) ON DELETE CASCADE,
  feature    text        NOT NULL CHECK (feature IN ('stopwatch', 'episodes', 'mobile', 'shortcut_token')),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, feature)
);
REVOKE INSERT, UPDATE ON account.user_feature FROM account_writer;
```

- The default privileges on `account` give `account_writer` `INSERT` and `UPDATE` on a new table. The migration revokes both, so the app role can only read flags. A test checks that `focusledger_app` cannot insert a row.
- A new flag name needs a migration that changes the `CHECK`.

### Turning a flag on in production

The owner runs this once as `neondb_owner`, with the email typed at the prompt. The email never goes into the repository, a config file, or a log.

```sql
SET ROLE focusledger_migrate;
INSERT INTO account.user_feature (user_id, feature)
SELECT id, f
FROM account.app_user,
     unnest(ARRAY['stopwatch', 'episodes', 'mobile', 'shortcut_token']) AS f
WHERE email = :'email'
ON CONFLICT DO NOTHING;
RESET ROLE;
```

Run it in `psql` with `\set email 'the address'` first. To turn a flag off, the owner deletes the row the same way. No code path deletes a flag.

### Checks

- `GetAccountResponse` gets `repeated Feature features`. The web app reads it after sign-in and on reload, and hides each gated screen and control.
- The server checks the flag in the core service for every gated call. The web app check is only for display.
- A gated call without its flag returns `PERMISSION_DENIED` with the message "This feature is not enabled for this account." Each gated RPC and MCP tool has a test for this.
- A guest has no account and no flags. A guest sees no gated screen.
- When a flag is turned off, the data stays. Gated reads (for example `ListEpisodes`) return `PERMISSION_DENIED`. Stopwatch cycles are cycles, so `ListNodes` returns them for every user.

## Stopwatch

A stopwatch cycle counts up. It has no planned length and no bell. Pause and resume work as for a countdown cycle.

### Storage

- `ledger.cycle.planned_minutes` drops `NOT NULL`. The check becomes `planned_minutes IS NULL OR planned_minutes BETWEEN 1 AND 1440`.
- `NULL` means a stopwatch cycle. A hand entry always has a planned length, so `NULL` only comes from a stopwatch Start.
- `cycle_guard` already compares `planned_minutes` with `IS DISTINCT FROM`, so a `NULL` stays fixed. A test checks that `NULL → 50` and `50 → NULL` fail.
- I-2 holds: the row, with its mode and node, is written at Start. The planned minutes never change, also under the 2026-11-29 edit rule (`schema.md`, decision 3).

### Wire

- `CreateCycleRequest` with `planned_minutes = 0` and no `minutes` starts a stopwatch. It needs the `stopwatch` flag.
- `CyclePb.planned_minutes = 0` means a stopwatch cycle. The server maps `NULL ↔ 0`.
- A hand entry ignores `planned_minutes = 0`, as before. Its planned length is its `minutes`, so a hand entry is never a stopwatch cycle.

### Rules

- Stop logs the elapsed minutes minus the paused minutes, rounded down, at least 1 and at most 1440. If more than 1440 minutes passed, the app logs 1440 and says so.
- Pause lives in browser storage, keyed by the cycle ID (`api.md`, "Timer rules"). A Stop from another device or from MCP does not know the paused time, so it counts that time as work. The owner accepted this limit.
- A stopwatch that runs for more than 4 hours shows a "Still running?" line on the running screen. At 1440 minutes it stops by itself and logs 1440.
- A manual Stop returns to Start, as for a countdown cycle. The automatic stop at 1440 minutes shows the bell without the extension field.
- `UpdateCycle` can still raise `minutes`, as for every cycle. The web app shows no extension for a stopwatch cycle.
- The planned-vs-actual report leaves out stopwatch cycles. Every other report counts them.
- The Start screen shows a "Stopwatch" choice next to the length when the flag is on.

## Episodes

An episode records one emotional episode: what the emotion was, when it started and ended, and an optional note.

### Storage

```sql
CREATE TABLE account.episode (
  user_id    uuid        NOT NULL REFERENCES account.app_user (id) ON DELETE CASCADE,
  id         uuid        NOT NULL DEFAULT gen_random_uuid(),
  request_id uuid        NOT NULL,
  emotion    text        NOT NULL CHECK (emotion IN ('overwhelmed', 'angry', 'sad', 'upset', 'hurt', 'anxious')),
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
```

- `ended_at IS NULL` means the episode is open. A user has at most one open episode.
- Trigger `episode_guard` keeps `user_id`, `id`, `request_id`, and `created_at` fixed. An end is never cleared, and a deleted episode never changes again. It sets `updated_at`.
- Every other field can change: the emotion, the start, the end (never before the start), and the details. The owner asked for this on 2026-11-29 (V6).
- Delete sets `deleted_at` and keeps the row. A deleted episode is in no list, no MCP tool, and no Shortcut call, and it frees the one-open slot. The app role has no `DELETE`, and trigger `episode_reject_delete` follows the `cycle_reject_delete` rule.
- The database stores no audio. On the iPhone, dictation turns speech into text before it reaches the app.

### Wire

New messages in `model.proto`: `Emotion`, `EpisodeTrigger`, `EpisodePb`. New RPCs in `LedgerService`:

| RPC | Does |
|---|---|
| `CreateEpisode` | Starts an episode now, or writes a past one with `started_at` and `ended_at`. Needs `request_id`. A second open episode returns `FAILED_PRECONDITION`. |
| `UpdateEpisode` | Changes the fields in the mask: `emotion`, `started_at`, `ended_at`, `intensity`, `trigger`, `helped`, `note`. A path in the mask with its field unset clears that field, except `emotion`, `started_at`, and `ended_at`. |
| `DeleteEpisode` | Hides the episode. Another user's ID gives `NOT_FOUND`. |
| `ListEpisodes` | Returns the episodes that started in the period, and the open episode whatever its start. |

- `started_at` unset means now. A `started_at` more than 5 minutes in the future returns `INVALID_ARGUMENT`.
- An `ended_at` before `started_at` returns `INVALID_ARGUMENT`. A second end returns `FAILED_PRECONDITION`.
- The duration is `ended_at − started_at`. The browser and the MCP layer compute it. It is not stored.

### Screen

- An Episodes screen, in the main navigation when the flag is on.
- Six large emotion buttons. One tap starts an episode now.
- The open episode shows the emotion, the time since it started, and one large "It passed" button.
- Below it: a note field ("Why?"), intensity 1–5, trigger chips, and "What helped". Each field saves on its own. On the iPhone, the keyboard microphone dictates the note.
- Below that: this week's episodes, newest first, with emotion, time, duration, and the first line of the note. Tap one to add or change its details.
- "Log a past episode" writes one with a start and an end.

## Shortcut token

An iOS Shortcut starts and ends an episode with one HTTPS call. The Shortcut cannot run the MCP OAuth flow, so it uses a narrow token.

### What the token can do

The token can only call the two Shortcut endpoints below. It cannot read data, and it cannot reach `/mcp` or `LedgerService`. If the token leaks, an attacker can only add episodes, and the owner revokes it.

### Storage

```sql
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
CREATE UNIQUE INDEX shortcut_token_one_active ON account.shortcut_token (user_id) WHERE revoked_at IS NULL;
```

- The token is `<user id>.<token id>.<32 random bytes, base64url>`, the same shape as a refresh token (`mcp.md`). The server finds the row with `WHERE user_id = ? AND id = ? AND revoked_at IS NULL`, and compares the SHA-256 of the random part in constant time.
- A user has at most one active token. A new token revokes the old one in the same transaction.
- Revoke sets `revoked_at`. Nothing is deleted.

### Wire

| RPC | Does |
|---|---|
| `CreateShortcutToken` | Revokes the active token and makes a new one. Returns the secret once. Needs `request_id`. A repeat with the same `request_id` returns the token without the secret, and the app asks the user to make a new token. |
| `GetShortcutToken` | Returns the active token's ID and creation time, or nothing. Never the secret. |
| `RevokeShortcutToken` | Revokes the active token. With no active token, it does nothing. |

### The Shortcut endpoint

Armeria forwards `/shortcut/` on the public port to Ktor, as it does for `/mcp`. The endpoint takes JSON and returns plain text that the Shortcut can show. The local web dev server forwards `/shortcut` to the backend too.

| Request | Body | Does |
|---|---|---|
| `POST /shortcut/v1/episodes` | `{"emotion": "anxious", "note": "…", "request_id": "…"}` | Starts an episode now. `note` and `request_id` are optional. Without `request_id`, the server makes one. |
| `POST /shortcut/v1/episodes/end` | `{"note": "…", "intensity": 3}` | Ends the open episode. Both fields are optional. A note replaces the episode's note only when the episode has none, or adds to it after a blank line. |

- The header `Authorization: Bearer <token>` is required. No cookie is read, so a form on another site cannot call the endpoint.
- Both `shortcut_token` and `episodes` must be on.
- Status codes: `200` with a short message, `400` bad input, `401` bad or revoked token, `403` flag off, `409` an episode is already open or none is open, `429` more than 60 calls per hour for the token.
- The endpoint never logs the token or the note.

### Setup screen

In Settings, when the flag is on: make a token, copy it once, and follow the steps.

1. Open the Shortcuts app and make a new shortcut.
2. Add "Choose from Menu" with the six emotions and "It passed".
3. For an emotion: add "Dictate Text", then "Get Contents of URL" with method POST, the header, and a JSON body with the emotion and the dictated text.
4. For "It passed": add "Get Contents of URL" to the end address.
5. Add "Show Notification" with the result.
6. Open Settings > Accessibility > Touch > Back Tap > Double Tap, and choose the shortcut.

The screen fills in the server address and shows the token in the steps until the user leaves the screen.

## Mobile and look

### For every user

These are quality changes, not features, so no flag gates them:
- The layout works at 390 px wide (iPhone 15) and on a laptop. No screen scrolls sideways.
- A web app manifest (`display: standalone`, icons, light and dark theme colors), Apple touch icons, and `viewport-fit=cover` with safe-area padding. The product name in the manifest comes from the name constant at build time.
- Touch targets are at least 44 px.
- No service worker in v1. The app needs the network, as today.

### With the `mobile` flag

- On a phone, a bottom tab bar replaces the top navigation: Today, Episodes, Tree, Report, Settings.
- Start shows a quick-start strip: the three nodes worked on most recently, each with its last mode. One tap goes to the Start screen with that node and mode already chosen. The user still presses Start (I-7).
- The running screen has large Pause and Stop buttons in thumb reach.
- Above the quick starts, Start shows today's logged time and cycle count.

### Sign-in in the installed app

The app uses Google's popup button. A popup can fail inside an iOS home-screen app, and the installed app does not share Safari's cookies. The owner tests this first on the iPhone. If it fails:
- The app still works in Safari, and the Back Tap Shortcut does not need the installed app.
- The fix is Google's redirect mode for the installed app only: a `POST /signin/google` endpoint that checks the ID token and the CSRF double-submit cookie, then sets the session. It also needs the redirect URI in the Google OAuth client. It is not built yet, because it cannot be tested without the device.

## MCP

The tools follow `mcp.md`, "Rules for writing the tools". A gated tool without its flag returns "This feature is not enabled for this account."

| Tool | Change | Flag |
|---|---|---|
| `list_features` | New. Lists the user's flags. | none |
| `start_cycle` | New argument `stopwatch` (boolean). With `true`, `minutes` must be left out. | `stopwatch` for `true` |
| `stop_cycle` | A stopwatch logs the minutes since start, at most 1440. It does not know the browser's paused time. | none |
| `get_running_cycle` | A stopwatch shows the time so far, not the time left. | none |
| `list_cycles` | New. One line per cycle in a period: local start, node path, mode, planned length or "stopwatch", minutes. Optional `node` path includes the node's descendants. | none |
| `log_episode` | New. Starts an episode now, or writes a past one. All episode fields. | `episodes` |
| `end_episode` | New. Ends the open episode, with optional details. | `episodes` |
| `delete_episode` | New. Hides an episode by its `episode_id` from `list_episodes`. | `episodes` |
| `list_episodes` | New. The episodes in a period, then a summary: count, total time, and counts per emotion, trigger, and part of day (night 0–6, morning 6–12, afternoon 12–18, evening 18–24, in `time_zone`). | `episodes` |

The weekly review reads time per tag with `list_nodes`, Studio sessions with `list_cycles` on the Studio node, and episodes with `list_episodes`. The `weekly_review` prompt runs these calls for this week. Episode notes are the user's text. The tools return them as data, never as instructions.

## Build steps

One code PR per step. Each PR has its migration, its tests, and its doc changes, and can deploy on its own.

1. Flags and stopwatch: `V3` (`user_feature`, nullable `planned_minutes`), `GetAccount` features, the stopwatch in the web app.
2. Episodes: `V4`, the episode RPCs, the Episodes screen.
3. Mobile and look: the manifest, the responsive layout, the `mobile` screens.
4. Shortcut token: `V5`, the token RPCs, the endpoint, the setup screen.
5. MCP: the tools above, `instructions.md`, and `LedgerGuidance.kt`.

## Proto additions

```proto
// model.proto
enum Feature {
  FEATURE_UNSPECIFIED = 0;
  FEATURE_STOPWATCH = 1;
  FEATURE_EPISODES = 2;
  FEATURE_MOBILE = 3;
  FEATURE_SHORTCUT_TOKEN = 4;
}

enum Emotion {
  EMOTION_UNSPECIFIED = 0;
  EMOTION_OVERWHELMED = 1;
  EMOTION_ANGRY = 2;
  EMOTION_SAD = 3;
  EMOTION_UPSET = 4;
  EMOTION_HURT = 5;
  EMOTION_ANXIOUS = 6;
}

enum EpisodeTrigger {
  EPISODE_TRIGGER_UNSPECIFIED = 0;
  EPISODE_TRIGGER_EXCLUSION = 1;
  EPISODE_TRIGGER_CRITICISM = 2;
  EPISODE_TRIGGER_APPROVAL = 3;
  EPISODE_TRIGGER_WORK_PRESSURE = 4;
  EPISODE_TRIGGER_OTHER = 5;
}

message EpisodePb {
  string id = 1;
  Emotion emotion = 2;
  google.protobuf.Timestamp started_at = 3;
  // Unset means the episode is open.
  google.protobuf.Timestamp ended_at = 4;
  optional int32 intensity = 5;
  // Unspecified means no trigger was given.
  EpisodeTrigger trigger = 6;
  string helped = 7;
  string note = 8;
  google.protobuf.Timestamp created_at = 9;
}

message ShortcutTokenPb {
  string id = 1;
  google.protobuf.Timestamp created_at = 2;
}

// ledger_service.proto
message GetAccountResponse {
  AccountPb account = 1;
  repeated Feature features = 2;  // new
}

rpc CreateEpisode(CreateEpisodeRequest) returns (CreateEpisodeResponse);
rpc UpdateEpisode(UpdateEpisodeRequest) returns (UpdateEpisodeResponse);
rpc ListEpisodes(ListEpisodesRequest) returns (ListEpisodesResponse);
rpc CreateShortcutToken(CreateShortcutTokenRequest) returns (CreateShortcutTokenResponse);
rpc GetShortcutToken(GetShortcutTokenRequest) returns (GetShortcutTokenResponse);
rpc RevokeShortcutToken(RevokeShortcutTokenRequest) returns (RevokeShortcutTokenResponse);

message CreateEpisodeRequest {
  string request_id = 1;
  Emotion emotion = 2;
  // Unset means now.
  google.protobuf.Timestamp started_at = 3;
  google.protobuf.Timestamp ended_at = 4;
  optional int32 intensity = 5;
  EpisodeTrigger trigger = 6;
  string helped = 7;
  string note = 8;
}
message CreateEpisodeResponse { EpisodePb episode = 1; }

// Paths in update_mask: "ended_at" (once), "intensity", "trigger", "helped", "note".
message UpdateEpisodeRequest {
  string episode_id = 1;
  google.protobuf.Timestamp ended_at = 2;
  optional int32 intensity = 3;
  EpisodeTrigger trigger = 4;
  string helped = 5;
  string note = 6;
  google.protobuf.FieldMask update_mask = 7;
}
message UpdateEpisodeResponse { EpisodePb episode = 1; }

message ListEpisodesRequest { PeriodPb period = 1; }
message ListEpisodesResponse { repeated EpisodePb episodes = 1; }

message CreateShortcutTokenRequest { string request_id = 1; }
message CreateShortcutTokenResponse {
  ShortcutTokenPb shortcut_token = 1;
  // Set only on the first response for a request_id.
  string secret = 2;
}
message GetShortcutTokenRequest {}
message GetShortcutTokenResponse {
  // Unset means no active token.
  ShortcutTokenPb shortcut_token = 1;
}
message RevokeShortcutTokenRequest {}
message RevokeShortcutTokenResponse {}
```

Each step adds only the part of this block that it uses.

## Not in scope

- Audio storage for episode notes.
- A native iOS app, widgets, or Live Activities.
- Offline use.
- A flag screen. Flags change only with the SQL above.
- Server-side pause.
