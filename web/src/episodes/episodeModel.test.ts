import { create } from "@bufbuild/protobuf";
import { timestampFromDate } from "@bufbuild/protobuf/wkt";
import { describe, expect, test } from "vitest";
import { Emotion, EpisodePbSchema } from "../gen/focusledger/v1/model_pb";
import {
  durationMinutes,
  firstLine,
  formatDuration,
  openEpisode,
} from "./episodeModel";

const START = new Date("2026-11-29T08:00:00Z");

function episode(endMinutes?: number) {
  return create(EpisodePbSchema, {
    id: String(endMinutes),
    emotion: Emotion.SAD,
    startedAt: timestampFromDate(START),
    endedAt:
      endMinutes === undefined
        ? undefined
        : timestampFromDate(new Date(START.getTime() + endMinutes * 60_000)),
  });
}

describe("episodeModel", () => {
  test("durationMinutes_endedEpisode_usesTheEnd", () => {
    expect(durationMinutes(episode(45), new Date("2026-11-30T00:00:00Z"))).toBe(
      45,
    );
  });

  test("durationMinutes_openEpisode_runsToNow", () => {
    expect(durationMinutes(episode(), new Date("2026-11-29T08:12:30Z"))).toBe(
      12,
    );
  });

  test("openEpisode_findsTheOneWithNoEnd", () => {
    const open = episode();

    expect(openEpisode([episode(10), open])).toBe(open);
    expect(openEpisode([episode(10)])).toBeUndefined();
  });

  test("formatDuration_hoursAndMinutes", () => {
    expect(formatDuration(45)).toBe("45 min");
    expect(formatDuration(60)).toBe("1 h");
    expect(formatDuration(80)).toBe("1 h 20 min");
  });

  test("firstLine_keepsOnlyTheFirstLine", () => {
    expect(firstLine("one\ntwo")).toBe("one");
  });
});
