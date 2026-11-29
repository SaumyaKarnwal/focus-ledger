import { fireEvent, render, screen } from "@testing-library/react";
import { expect, test, vi } from "vitest";
import { TabBar } from "./TabBar";

test("tabBar_marksTheCurrentPageAndOpensAnother", () => {
  const openReport = vi.fn();
  render(
    <TabBar
      current="today"
      tabs={[
        { view: "today", label: "Today", onOpen: () => {} },
        { view: "report", label: "Report", onOpen: openReport },
      ]}
    />,
  );

  expect(
    screen.getByRole("button", { name: "Today" }).getAttribute("aria-current"),
  ).toBe("page");
  fireEvent.click(screen.getByRole("button", { name: "Report" }));
  expect(openReport).toHaveBeenCalled();
});
