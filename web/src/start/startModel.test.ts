import { create } from "@bufbuild/protobuf";
import { timestampFromDate } from "@bufbuild/protobuf/wkt";
import { describe, expect, test } from "vitest";
import {
  CyclePbSchema,
  FocusMode,
  NodePbSchema,
  SettingsPbSchema,
} from "../gen/focusledger/v1/model_pb";
import { weekRange } from "../ledger/period";
import type { TodayData } from "../today/todayModel";
import { quickStarts, todaySoFar } from "./startModel";

const NOW = new Date("2026-11-29T15:00:00Z");

function cycle(hoursAgo: number, mode: FocusMode, minutes: number) {
  return create(CyclePbSchema, {
    mode,
    plannedMinutes: minutes,
    minutes,
    startedAt: timestampFromDate(
      new Date(NOW.getTime() - hoursAgo * 3_600_000),
    ),
  });
}

function data(): TodayData {
  const nodes = [
    create(NodePbSchema, { id: "", cycles: [cycle(1, FocusMode.SHALLOW, 10)] }),
    create(NodePbSchema, {
      id: "studio",
      name: "Studio deep dive",
      cycles: [
        cycle(2, FocusMode.DEEP_FOCUS, 90),
        cycle(30, FocusMode.EXECUTION, 50),
      ],
    }),
    create(NodePbSchema, {
      id: "paper",
      name: "Paper",
      cycles: [cycle(5, FocusMode.EXECUTION, 25)],
    }),
    create(NodePbSchema, { id: "idle", name: "Idle", cycles: [] }),
  ];
  return {
    email: "",
    settings: create(SettingsPbSchema, {}),
    allTimeNodes: nodes,
    weekNodes: nodes,
    week: weekRange(NOW, "UTC"),
  };
}

describe("startModel", () => {
  test("quickStarts_recentTasksFirstWithTheirLastMode", () => {
    expect(quickStarts(data())).toEqual([
      {
        nodeId: "studio",
        name: "Studio deep dive",
        mode: FocusMode.DEEP_FOCUS,
      },
      { nodeId: "paper", name: "Paper", mode: FocusMode.EXECUTION },
    ]);
  });

  test("todaySoFar_countsOnlyTodaysLoggedCycles", () => {
    expect(todaySoFar(data(), NOW, "UTC")).toEqual({
      minutes: 125,
      cycles: 3,
    });
  });
});
