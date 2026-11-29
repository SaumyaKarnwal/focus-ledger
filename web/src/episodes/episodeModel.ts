import { timestampDate } from "@bufbuild/protobuf/wkt";
import {
  Emotion,
  type EpisodePb,
  EpisodeTrigger,
} from "../gen/focusledger/v1/model_pb";

export const EMOTIONS: readonly Emotion[] = [
  Emotion.OVERWHELMED,
  Emotion.ANXIOUS,
  Emotion.ANGRY,
  Emotion.UPSET,
  Emotion.HURT,
  Emotion.SAD,
];

export const EMOTION_NAMES: Record<Emotion, string> = {
  [Emotion.UNSPECIFIED]: "",
  [Emotion.OVERWHELMED]: "Overwhelmed",
  [Emotion.ANGRY]: "Angry",
  [Emotion.SAD]: "Sad",
  [Emotion.UPSET]: "Upset",
  [Emotion.HURT]: "Hurt",
  [Emotion.ANXIOUS]: "Anxious",
};

export const TRIGGERS: readonly EpisodeTrigger[] = [
  EpisodeTrigger.EXCLUSION,
  EpisodeTrigger.CRITICISM,
  EpisodeTrigger.APPROVAL,
  EpisodeTrigger.WORK_PRESSURE,
  EpisodeTrigger.OTHER,
];

export const TRIGGER_NAMES: Record<EpisodeTrigger, string> = {
  [EpisodeTrigger.UNSPECIFIED]: "",
  [EpisodeTrigger.EXCLUSION]: "Exclusion",
  [EpisodeTrigger.CRITICISM]: "Criticism",
  [EpisodeTrigger.APPROVAL]: "Approval",
  [EpisodeTrigger.WORK_PRESSURE]: "Work pressure",
  [EpisodeTrigger.OTHER]: "Other",
};

/** The CSS key of an emotion's color in the theme. */
export function emotionKey(emotion: Emotion): string {
  return EMOTION_NAMES[emotion].toLowerCase();
}

export function startOf(episode: EpisodePb): Date {
  return episode.startedAt ? timestampDate(episode.startedAt) : new Date(0);
}

export function endOf(episode: EpisodePb): Date | undefined {
  return episode.endedAt ? timestampDate(episode.endedAt) : undefined;
}

/** The open episode, if any. The server allows at most one. */
export function openEpisode(
  episodes: readonly EpisodePb[],
): EpisodePb | undefined {
  return episodes.find((episode) => episode.endedAt === undefined);
}

/** Whole minutes from start to end, or to now while the episode is open. */
export function durationMinutes(episode: EpisodePb, now: Date): number {
  const end = endOf(episode) ?? now;
  return Math.max(
    0,
    Math.floor((end.getTime() - startOf(episode).getTime()) / 60_000),
  );
}

/** "45 min" or "1 h 20 min". */
export function formatDuration(minutes: number): string {
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`;
}

/** The first line of a note, for the list. */
export function firstLine(text: string): string {
  return text.split("\n")[0] ?? "";
}
