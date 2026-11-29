import { dayRange, isInRange } from "../ledger/period";
import {
  cycleStart,
  isInbox,
  isLogged,
  type LoggedMode,
  totalsOf,
} from "../ledger/rollup";
import {
  formatMinutes,
  knownCycles,
  pathOf,
  type TodayData,
} from "../today/todayModel";

export type TaskStrip = {
  name: string;
  path: string[];
  /** "3h 20m of 6h 20m planned", or the time so far when there is no estimate. */
  timeLine: string;
};

/** The bottom strip for a task. Undefined for the Inbox, which shows the empty strip. */
export function taskStrip(
  data: TodayData,
  nodeId: string,
): TaskStrip | undefined {
  const node = data.allTimeNodes.find(
    (listed) => !isInbox(listed) && listed.id === nodeId,
  );
  if (!node) return undefined;
  const logged = totalsOf(node.cycles).minutes;
  const planned = node.estimates.reduce(
    (sum, estimate) => sum + estimate.cycleCount * estimate.cycleMinutes,
    0,
  );
  return {
    name: node.name,
    path: pathOf(node, data.allTimeNodes),
    timeLine:
      planned > 0
        ? `${formatMinutes(logged)} of ${formatMinutes(planned)} planned`
        : `${formatMinutes(logged)} so far`,
  };
}

export type QuickStart = { nodeId: string; name: string; mode: LoggedMode };

/** The open tasks worked on most recently, each with the mode of its last cycle. */
export function quickStarts(data: TodayData, limit = 3): QuickStart[] {
  return data.allTimeNodes
    .filter((node) => !isInbox(node) && !node.closed)
    .flatMap((node) =>
      node.cycles.map((cycle) => ({ node, cycle, start: cycleStart(cycle) })),
    )
    .sort((left, right) => right.start.getTime() - left.start.getTime())
    .reduce<QuickStart[]>(
      (picked, { node, cycle }) =>
        picked.some((quick) => quick.nodeId === node.id)
          ? picked
          : [
              ...picked,
              {
                nodeId: node.id,
                name: node.name,
                mode: cycle.mode as LoggedMode,
              },
            ],
      [],
    )
    .slice(0, limit);
}

/** Today's logged time and cycle count, for the line above the quick starts. */
export function todaySoFar(
  data: TodayData,
  now: Date,
  timeZone: string,
): { minutes: number; cycles: number } {
  const today = dayRange(now, timeZone);
  const logged = knownCycles(data)
    .filter(isLogged)
    .filter((cycle) => isInRange(cycleStart(cycle), today));
  return {
    minutes: logged.reduce((sum, cycle) => sum + cycle.minutes, 0),
    cycles: logged.length,
  };
}
