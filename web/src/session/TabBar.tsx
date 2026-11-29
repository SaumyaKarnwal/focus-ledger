import type { View } from "../addresses";

type Tab = { view: View; label: string; onOpen: () => void };

/**
 * The phone tab bar (flag "mobile"). CSS shows it only on a narrow screen, and
 * the header links then step aside.
 */
export function TabBar({ tabs, current }: { tabs: Tab[]; current: View }) {
  return (
    <nav className="tab-bar" aria-label="Pages">
      {tabs.map((tab) => (
        <button
          key={tab.view}
          type="button"
          className="tab-bar-item"
          aria-current={tab.view === current ? "page" : undefined}
          onClick={tab.onOpen}
        >
          <TabIcon view={tab.view} />
          <span>{tab.label}</span>
        </button>
      ))}
    </nav>
  );
}

const ICON_PATHS: Record<View, string> = {
  today: "M10 3a7 7 0 1 0 0 14a7 7 0 1 0 0-14M10 6v4l3 2",
  episodes:
    "M10 17s-6-3.6-6-8a3.5 3.5 0 0 1 6-2.4A3.5 3.5 0 0 1 16 9c0 4.4-6 8-6 8z",
  tree: "M4 5h12M7 10h9M10 15h6M4 5v10h3",
  report: "M4 16V9M10 16V4M16 16v-5",
  settings:
    "M10 7a3 3 0 1 0 0 6a3 3 0 1 0 0-6M10 2v2M10 16v2M2 10h2M16 10h2M4.3 4.3l1.4 1.4M14.3 14.3l1.4 1.4M4.3 15.7l1.4-1.4M14.3 5.7l1.4-1.4",
};

function TabIcon({ view }: { view: View }) {
  return (
    <svg
      width="22"
      height="22"
      viewBox="0 0 20 20"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.6"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d={ICON_PATHS[view]} />
    </svg>
  );
}
