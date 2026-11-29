import { create } from "@bufbuild/protobuf";
import { withRetry } from "../api/retry";
import { errorText, type OnSessionFailure } from "../session/sessionFailure";
import {
  FieldMaskSchema,
  type Timestamp,
  timestampFromDate,
} from "@bufbuild/protobuf/wkt";
import { type FormEvent, useEffect, useState } from "react";
import type { Ledger } from "../api/ledger";
import { newRequestId } from "../api/requestId";
import {
  type Emotion,
  type EpisodePb,
  EpisodeTrigger,
} from "../gen/focusledger/v1/model_pb";
import {
  formatShortDate,
  localDateString,
  localTimeString,
  toPeriodPb,
  weekRange,
  zonedDateTimeToInstant,
} from "../ledger/period";
import type { TimerChip } from "../session/sessionTimer";
import { ScreenHeader } from "../start/ScreenHeader";
import { useNow } from "../useNow";
import {
  durationMinutes,
  EMOTION_NAMES,
  endOf,
  EMOTIONS,
  emotionKey,
  firstLine,
  formatDuration,
  openEpisode,
  startOf,
  TRIGGER_NAMES,
  TRIGGERS,
} from "./episodeModel";

type Props = {
  client: Ledger;
  email: string;
  timeZone: string;
  onOpenStart: () => void;
  onOpenTasks: () => void;
  onOpenReport: () => void;
  onOpenSettings: () => void;
  onSignOut: () => void;
  session?: { timer?: TimerChip; homeLabel: string };
  retryDelaysMs?: readonly number[];
  onSessionFailure?: OnSessionFailure;
};

type Detail =
  | "emotion"
  | "started_at"
  | "ended_at"
  | "intensity"
  | "trigger"
  | "helped"
  | "note";

/** One detail's new value. A missing value clears the field. */
type DetailValue = {
  emotion?: Emotion;
  startedAt?: Timestamp;
  endedAt?: Timestamp;
  intensity?: number;
  trigger?: EpisodeTrigger;
  helped?: string;
  note?: string;
};

/** The emotion episode log (docs/personal-features.md, "Episodes"). */
export function EpisodesPage({
  client,
  email,
  timeZone,
  onOpenStart,
  onOpenTasks,
  onOpenReport,
  onOpenSettings,
  onSignOut,
  session,
  retryDelaysMs,
  onSessionFailure,
}: Props) {
  const now = useNow();
  const [episodes, setEpisodes] = useState<EpisodePb[]>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const [editing, setEditing] = useState<string>();
  const [loads, setLoads] = useState(0);

  useEffect(() => {
    let current = true;
    const request = { period: toPeriodPb(weekRange(new Date(), timeZone)) };
    withRetry(() => client.listEpisodes(request), retryDelaysMs).then(
      (response) => current && setEpisodes(response.episodes),
      (reason: unknown) =>
        current && !onSessionFailure?.(reason) && setError(errorText(reason)),
    );
    return () => {
      current = false;
    };
  }, [client, timeZone, loads, retryDelaysMs, onSessionFailure]);

  // Starting and ending an episode lock the big buttons; a detail save never
  // does, so a tap right after typing a note is not lost.
  const act = async (action: () => Promise<unknown>, lock = true) => {
    if (lock) setBusy(true);
    setError(undefined);
    try {
      await withRetry(action, retryDelaysMs);
      setLoads((count) => count + 1);
    } catch (reason) {
      if (!onSessionFailure?.(reason)) setError(errorText(reason));
    } finally {
      if (lock) setBusy(false);
    }
  };

  const start = (emotion: Emotion) => {
    const request = { requestId: newRequestId(), emotion };
    return act(() => client.createEpisode(request));
  };

  const end = (episode: EpisodePb) => {
    const request = {
      episodeId: episode.id,
      endedAt: timestampFromDate(new Date()),
      updateMask: create(FieldMaskSchema, { paths: ["ended_at"] }),
    };
    return act(() => client.updateEpisode(request));
  };

  const saveDetail = (
    episode: EpisodePb,
    detail: Detail,
    value: DetailValue,
  ) => {
    const request = {
      episodeId: episode.id,
      ...value,
      updateMask: create(FieldMaskSchema, { paths: [detail] }),
    };
    return act(() => client.updateEpisode(request), false);
  };

  const remove = (episode: EpisodePb) => {
    const request = { episodeId: episode.id };
    setEditing(undefined);
    return act(() => client.deleteEpisode(request));
  };

  const open = episodes && openEpisode(episodes);
  const past = episodes?.filter((episode) => episode !== open) ?? [];

  return (
    <div className="tasks-page settings-page episodes-page" data-surface="page">
      <ScreenHeader
        now={now}
        timeZone={timeZone}
        email={email}
        current="episodes"
        onOpenHome={onOpenStart}
        onOpenTasks={onOpenTasks}
        onOpenReport={onOpenReport}
        onOpenSettings={onOpenSettings}
        onSignOut={onSignOut}
        timer={session?.timer}
        homeLabel={session?.homeLabel}
      />
      <main className="settings-main episodes-main">
        {error && (
          <p className="alert" role="alert">
            {error}
          </p>
        )}
        {episodes === undefined ? (
          <p className="episodes-loading">Loading…</p>
        ) : open ? (
          <section
            className="settings-card episode-open"
            data-emotion={emotionKey(open.emotion)}
            aria-labelledby="episode-open-title"
          >
            <p className="episode-eyebrow">Right now</p>
            <h2 id="episode-open-title" className="episode-open-name">
              {EMOTION_NAMES[open.emotion]}
            </h2>
            <p className="episode-open-since">
              since {localTimeString(startOf(open), timeZone)} ·{" "}
              {formatDuration(durationMinutes(open, now))}
            </p>
            <button
              type="button"
              className="episode-passed"
              disabled={busy}
              onClick={() => void end(open)}
            >
              It passed
            </button>
            <EpisodeDetails
              episode={open}
              timeZone={timeZone}
              onSave={(detail, value) => void saveDetail(open, detail, value)}
              onDelete={() => void remove(open)}
            />
          </section>
        ) : (
          <section className="settings-card" aria-labelledby="episode-start">
            <div className="settings-card-head">
              <h2 id="episode-start">How do you feel?</h2>
              <p>
                One tap starts an episode now. Add the why while it is fresh.
              </p>
            </div>
            <div className="episode-emotions">
              {EMOTIONS.map((emotion) => (
                <button
                  key={emotion}
                  type="button"
                  className="episode-emotion"
                  data-emotion={emotionKey(emotion)}
                  disabled={busy}
                  onClick={() => void start(emotion)}
                >
                  {EMOTION_NAMES[emotion]}
                </button>
              ))}
            </div>
          </section>
        )}
        {episodes !== undefined && (
          <section className="settings-card" aria-labelledby="episode-week">
            <div className="settings-card-head">
              <h2 id="episode-week">This week</h2>
              <p>
                {past.length === 0
                  ? "No episodes this week."
                  : `${past.length} ${past.length === 1 ? "episode" : "episodes"}, ${formatDuration(
                      past.reduce(
                        (sum, episode) => sum + durationMinutes(episode, now),
                        0,
                      ),
                    )} in all.`}
              </p>
            </div>
            <ul className="episode-list">
              {past.map((episode) => (
                <li key={episode.id} data-emotion={emotionKey(episode.emotion)}>
                  <button
                    type="button"
                    className="episode-row"
                    aria-expanded={editing === episode.id}
                    onClick={() =>
                      setEditing((current) =>
                        current === episode.id ? undefined : episode.id,
                      )
                    }
                  >
                    <span className="episode-dot" aria-hidden="true" />
                    <span className="episode-row-main">
                      <span className="episode-row-name">
                        {EMOTION_NAMES[episode.emotion]}
                      </span>
                      {episode.note && (
                        <span className="episode-row-note">
                          {firstLine(episode.note)}
                        </span>
                      )}
                    </span>
                    <span className="episode-row-when">
                      {formatShortDate(startOf(episode), timeZone)}{" "}
                      {localTimeString(startOf(episode), timeZone)}
                      <span>
                        {formatDuration(durationMinutes(episode, now))}
                      </span>
                    </span>
                  </button>
                  {editing === episode.id && (
                    <EpisodeDetails
                      episode={episode}
                      timeZone={timeZone}
                      onSave={(detail, value) =>
                        void saveDetail(episode, detail, value)
                      }
                      onDelete={() => void remove(episode)}
                    />
                  )}
                </li>
              ))}
            </ul>
          </section>
        )}
        {episodes !== undefined && (
          <PastEpisodeForm
            busy={busy}
            timeZone={timeZone}
            onSave={(emotion, startedAt, minutes, note) => {
              const request = {
                requestId: newRequestId(),
                emotion,
                startedAt: timestampFromDate(startedAt),
                endedAt: timestampFromDate(
                  new Date(startedAt.getTime() + minutes * 60_000),
                ),
                note,
              };
              return act(() => client.createEpisode(request));
            }}
          />
        )}
      </main>
    </div>
  );
}

function EpisodeDetails({
  episode,
  timeZone,
  onSave,
  onDelete,
}: {
  episode: EpisodePb;
  timeZone: string;
  onSave: (detail: Detail, value: DetailValue) => void;
  onDelete: () => void;
}) {
  const [note, setNote] = useState(episode.note);
  const [helped, setHelped] = useState(episode.helped);
  const [confirming, setConfirming] = useState(false);
  const ended = endOf(episode);
  return (
    <div className="episode-details">
      <label className="episode-field">
        <span>Emotion</span>
        <select
          value={episode.emotion}
          onChange={(event) =>
            onSave("emotion", { emotion: Number(event.target.value) })
          }
        >
          {EMOTIONS.map((option) => (
            <option key={option} value={option}>
              {EMOTION_NAMES[option]}
            </option>
          ))}
        </select>
      </label>
      <div className="episode-times">
        <TimeField
          label="Started"
          instant={startOf(episode)}
          timeZone={timeZone}
          onSave={(instant) =>
            onSave("started_at", { startedAt: timestampFromDate(instant) })
          }
        />
        {ended && (
          <TimeField
            label="Ended"
            instant={ended}
            timeZone={timeZone}
            onSave={(instant) =>
              onSave("ended_at", { endedAt: timestampFromDate(instant) })
            }
          />
        )}
      </div>
      <label className="episode-field">
        <span>Why?</span>
        <textarea
          rows={3}
          value={note}
          maxLength={4000}
          placeholder="Type, or tap the microphone on the keyboard to dictate."
          onChange={(event) => setNote(event.target.value)}
          onBlur={() => note !== episode.note && onSave("note", { note })}
        />
      </label>
      <fieldset className="episode-field">
        <legend>Intensity</legend>
        <div className="episode-chips">
          {[1, 2, 3, 4, 5].map((level) => (
            <button
              key={level}
              type="button"
              aria-pressed={episode.intensity === level}
              onClick={() =>
                onSave(
                  "intensity",
                  episode.intensity === level ? {} : { intensity: level },
                )
              }
            >
              {level}
            </button>
          ))}
        </div>
      </fieldset>
      <fieldset className="episode-field">
        <legend>Trigger</legend>
        <div className="episode-chips">
          {TRIGGERS.map((trigger) => (
            <button
              key={trigger}
              type="button"
              aria-pressed={episode.trigger === trigger}
              onClick={() =>
                onSave("trigger", {
                  trigger:
                    episode.trigger === trigger
                      ? EpisodeTrigger.UNSPECIFIED
                      : trigger,
                })
              }
            >
              {TRIGGER_NAMES[trigger]}
            </button>
          ))}
        </div>
      </fieldset>
      <label className="episode-field">
        <span>What helped</span>
        <input
          type="text"
          value={helped}
          maxLength={1000}
          onChange={(event) => setHelped(event.target.value)}
          onBlur={() =>
            helped !== episode.helped && onSave("helped", { helped })
          }
        />
      </label>
      {confirming ? (
        <div
          className="episode-delete"
          role="group"
          aria-label="Delete this episode?"
        >
          <span>Delete this episode?</span>
          <button
            type="button"
            className="episode-delete-yes"
            onClick={onDelete}
          >
            Delete
          </button>
          <button type="button" onClick={() => setConfirming(false)}>
            Keep
          </button>
        </div>
      ) : (
        <button
          type="button"
          className="episode-delete-ask"
          onClick={() => setConfirming(true)}
        >
          Delete episode
        </button>
      )}
    </div>
  );
}

/** A date and time in the user's zone. It saves when the field loses focus. */
function TimeField({
  label,
  instant,
  timeZone,
  onSave,
}: {
  label: string;
  instant: Date;
  timeZone: string;
  onSave: (instant: Date) => void;
}) {
  const initial = `${localDateString(instant, timeZone)}T${localTimeString(instant, timeZone)}`;
  const [value, setValue] = useState(initial);
  return (
    <label className="episode-field">
      <span>{label}</span>
      <input
        type="datetime-local"
        value={value}
        onChange={(event) => setValue(event.target.value)}
        onBlur={() => {
          if (value === initial || !value.includes("T")) return;
          const [date, time] = value.split("T");
          onSave(zonedDateTimeToInstant(date!, time!, timeZone));
        }}
      />
    </label>
  );
}

function PastEpisodeForm({
  busy,
  timeZone,
  onSave,
}: {
  busy: boolean;
  timeZone: string;
  onSave: (
    emotion: Emotion,
    startedAt: Date,
    minutes: number,
    note: string,
  ) => Promise<unknown>;
}) {
  const [emotion, setEmotion] = useState<Emotion>(EMOTIONS[0]!);
  const [start, setStart] = useState("");
  const [minutes, setMinutes] = useState("30");
  const [note, setNote] = useState("");
  const length = Number(minutes);
  const valid =
    start !== "" && Number.isInteger(length) && length >= 1 && length <= 1440;
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!valid) return;
    const [date, time] = start.split("T");
    void onSave(
      emotion,
      zonedDateTimeToInstant(date!, time!, timeZone),
      length,
      note,
    ).then(() => {
      setStart("");
      setNote("");
    });
  };
  return (
    <details className="settings-card episode-past">
      <summary>Log a past episode</summary>
      <form className="episode-details" onSubmit={submit}>
        <label className="episode-field">
          <span>Emotion</span>
          <select
            value={emotion}
            onChange={(event) => setEmotion(Number(event.target.value))}
          >
            {EMOTIONS.map((option) => (
              <option key={option} value={option}>
                {EMOTION_NAMES[option]}
              </option>
            ))}
          </select>
        </label>
        <label className="episode-field">
          <span>Started</span>
          <input
            type="datetime-local"
            value={start}
            onChange={(event) => setStart(event.target.value)}
          />
        </label>
        <label className="episode-field">
          <span>Minutes</span>
          <input
            type="number"
            inputMode="numeric"
            min={1}
            max={1440}
            value={minutes}
            onChange={(event) => setMinutes(event.target.value)}
          />
        </label>
        <label className="episode-field">
          <span>Why?</span>
          <textarea
            rows={2}
            value={note}
            maxLength={4000}
            onChange={(event) => setNote(event.target.value)}
          />
        </label>
        <button
          type="submit"
          className="episode-save"
          disabled={busy || !valid}
        >
          Save
        </button>
      </form>
    </details>
  );
}
