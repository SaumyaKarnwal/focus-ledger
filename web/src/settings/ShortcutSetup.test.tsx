import { create } from "@bufbuild/protobuf";
import { timestampFromDate } from "@bufbuild/protobuf/wkt";
import { fireEvent, render, screen } from "@testing-library/react";
import { expect, test, vi } from "vitest";
import type { Ledger } from "../api/ledger";
import { ShortcutTokenPbSchema } from "../gen/focusledger/v1/model_pb";
import { ShortcutSetup } from "./ShortcutSetup";

function fakeClient() {
  const token = create(ShortcutTokenPbSchema, {
    id: "t1",
    createdAt: timestampFromDate(new Date("2026-11-29T08:00:00Z")),
  });
  return {
    getShortcutToken: vi.fn(async () => ({ shortcutToken: undefined })),
    createShortcutToken: vi.fn(async () => ({
      shortcutToken: token,
      secret: "user.t1.fake-secret",
    })),
    revokeShortcutToken: vi.fn(async () => ({})),
  };
}

test("makeToken_showsTheSecretOnceInTheSteps", async () => {
  const client = fakeClient();
  render(<ShortcutSetup client={client as unknown as Ledger} timeZone="UTC" />);

  expect(await screen.findByText("No token yet.")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Make a token" }));

  expect(await screen.findByText("user.t1.fake-secret")).toBeTruthy();
  expect(screen.getByText("Bearer user.t1.fake-secret")).toBeTruthy();
  expect(screen.getByRole("button", { name: "Revoke" })).toBeTruthy();
});

test("revoke_removesTheToken", async () => {
  const client = fakeClient();
  render(<ShortcutSetup client={client as unknown as Ledger} timeZone="UTC" />);
  fireEvent.click(await screen.findByRole("button", { name: "Make a token" }));
  fireEvent.click(await screen.findByRole("button", { name: "Revoke" }));

  expect(await screen.findByText("No token yet.")).toBeTruthy();
  expect(client.revokeShortcutToken).toHaveBeenCalled();
  expect(screen.queryByText("user.t1.fake-secret")).toBeNull();
});
