import { create } from "@bufbuild/protobuf";
import { timestampFromDate } from "@bufbuild/protobuf/wkt";
import { fireEvent, render, screen } from "@testing-library/react";
import { expect, test, vi } from "vitest";
import { CyclePbSchema, FocusMode } from "../gen/focusledger/v1/model_pb";
import { EntriesCard } from "./EntriesCard";
import { updateCycleRequest } from "./cycleEdit";

const cycle = create(CyclePbSchema, {
  id: "c1",
  mode: FocusMode.DEEP_FOCUS,
  plannedMinutes: 50,
  minutes: 50,
  startedAt: timestampFromDate(new Date("2026-11-27T09:00:00Z")),
});

function renderCard(onSave = vi.fn(), onDelete = vi.fn()) {
  render(
    <EntriesCard
      cycles={[cycle]}
      timeZone="UTC"
      busy={false}
      onSave={onSave}
      onDelete={onDelete}
    />,
  );
  fireEvent.click(screen.getByRole("button", { name: /27 Nov/ }));
  return { onSave, onDelete };
}

test("edit_sendsModeStartAndMinutes", () => {
  const { onSave } = renderCard();

  fireEvent.change(screen.getByRole("combobox", { name: "Mode" }), {
    target: { value: String(FocusMode.SHALLOW) },
  });
  fireEvent.change(screen.getByRole("spinbutton", { name: "Minutes" }), {
    target: { value: "35" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Save" }));

  expect(onSave).toHaveBeenCalledWith({
    cycleId: "c1",
    mode: FocusMode.SHALLOW,
    startedAt: new Date("2026-11-27T09:00:00Z"),
    minutes: 35,
  });
});

test("delete_asksFirst", () => {
  const { onDelete } = renderCard();

  fireEvent.click(screen.getByRole("button", { name: "Delete entry" }));
  expect(onDelete).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: "Delete" }));

  expect(onDelete).toHaveBeenCalledWith("c1");
});

test("updateCycleRequest_namesTheThreeFields", () => {
  expect(
    updateCycleRequest({
      cycleId: "c1",
      mode: FocusMode.EXECUTION,
      startedAt: new Date("2026-11-27T09:00:00Z"),
      minutes: 20,
    }).updateMask.paths,
  ).toEqual(["mode", "started_at", "minutes"]);
});
