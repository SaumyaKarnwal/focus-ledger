import { timestampFromDate } from "@bufbuild/protobuf/wkt";
import type { LoggedMode } from "../ledger/rollup";

/** One cycle change, as the page sends it to UpdateCycle. */
export type CycleEdit = {
  cycleId: string;
  mode: LoggedMode;
  startedAt: Date;
  minutes: number;
};

/** The UpdateCycle request for an edit. */
export function updateCycleRequest(edit: CycleEdit) {
  return {
    cycleId: edit.cycleId,
    mode: edit.mode,
    startedAt: timestampFromDate(edit.startedAt),
    minutes: edit.minutes,
    updateMask: { paths: ["mode", "started_at", "minutes"] },
  };
}
