import { useState } from "react";
import type { CyclePb } from "../gen/focusledger/v1/model_pb";
import {
  formatShortDate,
  localDateString,
  localTimeString,
  zonedDateTimeToInstant,
} from "../ledger/period";
import {
  cycleStart,
  isLogged,
  isStopwatch,
  LOGGED_MODES,
  type LoggedMode,
} from "../ledger/rollup";
import { formatMinutes, MODE_NAMES } from "../today/todayModel";
import type { CycleEdit } from "./cycleEdit";

/**
 * The task's own logged cycles, newest first. Each one can be corrected or
 * deleted; a delete hides it from every total.
 */
export function EntriesCard({
  cycles,
  timeZone,
  busy,
  onSave,
  onDelete,
}: {
  cycles: readonly CyclePb[];
  timeZone: string;
  busy: boolean;
  onSave: (edit: CycleEdit) => void;
  onDelete: (cycleId: string) => void;
}) {
  const [open, setOpen] = useState<string>();
  const logged = cycles
    .filter(isLogged)
    .sort(
      (left, right) => cycleStart(right).getTime() - cycleStart(left).getTime(),
    );
  return (
    <section className="task-card entries" aria-labelledby="entries-title">
      <div className="task-card-head">
        <h2 id="entries-title" className="task-card-title">
          Entries
        </h2>
      </div>
      {logged.length === 0 ? (
        <p className="entries-empty">No time logged on this task yet.</p>
      ) : (
        <ul className="entries-list">
          {logged.map((cycle) => (
            <li key={cycle.id}>
              <button
                type="button"
                className="entries-row"
                aria-expanded={open === cycle.id}
                onClick={() =>
                  setOpen((current) =>
                    current === cycle.id ? undefined : cycle.id,
                  )
                }
              >
                <span className="entries-when">
                  {formatShortDate(cycleStart(cycle), timeZone)}{" "}
                  {localTimeString(cycleStart(cycle), timeZone)}
                </span>
                <span className="entries-mode">
                  {MODE_NAMES[cycle.mode as LoggedMode]}
                  {isStopwatch(cycle) && " · stopwatch"}
                </span>
                <span className="entries-minutes">
                  {formatMinutes(cycle.minutes)}
                </span>
              </button>
              {open === cycle.id && (
                <EntryEditor
                  cycle={cycle}
                  minutes={cycle.minutes}
                  timeZone={timeZone}
                  busy={busy}
                  onSave={(edit) => {
                    onSave(edit);
                    setOpen(undefined);
                  }}
                  onDelete={() => {
                    onDelete(cycle.id);
                    setOpen(undefined);
                  }}
                />
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function EntryEditor({
  cycle,
  minutes,
  timeZone,
  busy,
  onSave,
  onDelete,
}: {
  cycle: CyclePb;
  minutes: number;
  timeZone: string;
  busy: boolean;
  onSave: (edit: CycleEdit) => void;
  onDelete: () => void;
}) {
  const start = cycleStart(cycle);
  const [mode, setMode] = useState(cycle.mode as LoggedMode);
  const [when, setWhen] = useState(
    `${localDateString(start, timeZone)}T${localTimeString(start, timeZone)}`,
  );
  const [length, setLength] = useState(String(minutes));
  const [confirming, setConfirming] = useState(false);
  const lengthValue = Number(length);
  const valid =
    when.includes("T") &&
    Number.isInteger(lengthValue) &&
    lengthValue >= 1 &&
    lengthValue <= 1440;
  const save = () => {
    const [date, time] = when.split("T");
    onSave({
      cycleId: cycle.id,
      mode,
      startedAt: zonedDateTimeToInstant(date!, time!, timeZone),
      minutes: lengthValue,
    });
  };
  return (
    <div className="entries-editor">
      <label>
        <span>Mode</span>
        <select
          value={mode}
          onChange={(event) =>
            setMode(Number(event.target.value) as LoggedMode)
          }
        >
          {LOGGED_MODES.map((option) => (
            <option key={option} value={option}>
              {MODE_NAMES[option]}
            </option>
          ))}
        </select>
      </label>
      <label>
        <span>Started</span>
        <input
          type="datetime-local"
          value={when}
          onChange={(event) => setWhen(event.target.value)}
        />
      </label>
      <label>
        <span>Minutes</span>
        <input
          type="number"
          inputMode="numeric"
          min={1}
          max={1440}
          value={length}
          onChange={(event) => setLength(event.target.value)}
        />
      </label>
      <div className="entries-actions">
        <button
          type="button"
          className="entries-save"
          disabled={busy || !valid}
          onClick={save}
        >
          Save
        </button>
        {confirming ? (
          <>
            <span>Delete this entry?</span>
            <button
              type="button"
              className="entries-delete-yes"
              onClick={onDelete}
            >
              Delete
            </button>
            <button type="button" onClick={() => setConfirming(false)}>
              Keep
            </button>
          </>
        ) : (
          <button
            type="button"
            className="entries-delete"
            onClick={() => setConfirming(true)}
          >
            Delete entry
          </button>
        )}
      </div>
    </div>
  );
}
