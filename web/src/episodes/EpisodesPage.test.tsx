import { create } from "@bufbuild/protobuf";
import { timestampFromDate } from "@bufbuild/protobuf/wkt";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, test, vi } from "vitest";
import type { Ledger } from "../api/ledger";
import {
  Emotion,
  type EpisodePb,
  EpisodePbSchema,
} from "../gen/focusledger/v1/model_pb";
import { EpisodesPage } from "./EpisodesPage";

/** The three episode calls over a list in memory. */
function fakeClient(initial: EpisodePb[] = []) {
  const episodes = [...initial];
  const calls: string[] = [];
  const client = {
    deleteEpisode: vi.fn(async (request: { episodeId: string }) => {
      calls.push(`delete ${request.episodeId}`);
      const index = episodes.findIndex((e) => e.id === request.episodeId);
      episodes.splice(index, 1);
      return {};
    }),
    listEpisodes: vi.fn(async () => ({ episodes: [...episodes] })),
    createEpisode: vi.fn(async (request: { emotion: Emotion }) => {
      calls.push(`create ${request.emotion}`);
      const created = create(EpisodePbSchema, {
        id: `e${episodes.length}`,
        emotion: request.emotion,
        startedAt: timestampFromDate(new Date()),
      });
      episodes.unshift(created);
      return { episode: created };
    }),
    updateEpisode: vi.fn(
      async (request: {
        episodeId: string;
        updateMask?: { paths: string[] };
      }) => {
        calls.push(`update ${request.updateMask?.paths.join(",")}`);
        const index = episodes.findIndex((e) => e.id === request.episodeId);
        episodes[index] = create(EpisodePbSchema, {
          ...episodes[index],
          endedAt: timestampFromDate(new Date()),
        });
        return { episode: episodes[index] };
      },
    ),
  };
  return { client: client as unknown as Ledger, calls };
}

function renderPage(client: Ledger) {
  render(
    <EpisodesPage
      client={client}
      email="owner@example.com"
      timeZone="UTC"
      onOpenStart={() => {}}
      onOpenTasks={() => {}}
      onOpenReport={() => {}}
      onOpenSettings={() => {}}
      onSignOut={() => {}}
    />,
  );
}

describe("EpisodesPage", () => {
  test("oneTapOnAnEmotion_startsAnEpisodeAndShowsItPassed", async () => {
    const { client, calls } = fakeClient();
    renderPage(client);

    fireEvent.click(await screen.findByRole("button", { name: "Anxious" }));

    expect(
      await screen.findByRole("button", { name: "It passed" }),
    ).toBeTruthy();
    expect(calls).toEqual([`create ${Emotion.ANXIOUS}`]);
  });

  test("itPassed_endsTheOpenEpisode", async () => {
    const open = create(EpisodePbSchema, {
      id: "open",
      emotion: Emotion.HURT,
      startedAt: timestampFromDate(new Date(Date.now() - 600_000)),
    });
    const { client, calls } = fakeClient([open]);
    renderPage(client);

    fireEvent.click(await screen.findByRole("button", { name: "It passed" }));

    expect(
      await screen.findByRole("heading", { name: "How do you feel?" }),
    ).toBeTruthy();
    expect(calls).toEqual(["update ended_at"]);
    expect(screen.getByText("1 episode, 10 min in all.")).toBeTruthy();
  });

  test("itPassed_rightAfterANoteSave_stillEndsTheEpisode", async () => {
    const open = create(EpisodePbSchema, {
      id: "open",
      emotion: Emotion.SAD,
      startedAt: timestampFromDate(new Date(Date.now() - 60_000)),
    });
    const { client, calls } = fakeClient([open]);
    renderPage(client);
    const [note] = await screen.findAllByRole("textbox", { name: "Why?" });

    fireEvent.change(note!, { target: { value: "the call" } });
    fireEvent.blur(note!);
    fireEvent.click(screen.getByRole("button", { name: "It passed" }));

    await screen.findByRole("heading", { name: "How do you feel?" });
    expect(calls).toEqual(["update note", "update ended_at"]);
  });

  test("delete_asksFirstThenRemovesTheEpisode", async () => {
    const past = create(EpisodePbSchema, {
      id: "past",
      emotion: Emotion.UPSET,
      startedAt: timestampFromDate(new Date(Date.now() - 3_600_000)),
      endedAt: timestampFromDate(new Date(Date.now() - 1_800_000)),
    });
    const { client, calls } = fakeClient([past]);
    renderPage(client);

    await screen.findByText("1 episode, 30 min in all.");
    fireEvent.click(document.querySelector(".episode-row")!);
    fireEvent.click(screen.getByRole("button", { name: "Delete episode" }));
    expect(calls).toEqual([]);
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByText("No episodes this week.")).toBeTruthy();
    expect(calls).toEqual(["delete past"]);
  });

  test("emotion_canBeChanged", async () => {
    const open = create(EpisodePbSchema, {
      id: "open",
      emotion: Emotion.SAD,
      startedAt: timestampFromDate(new Date(Date.now() - 60_000)),
    });
    const { client, calls } = fakeClient([open]);
    renderPage(client);
    const [emotion] = await screen.findAllByRole("combobox", {
      name: "Emotion",
    });

    fireEvent.change(emotion!, { target: { value: String(Emotion.HURT) } });

    await vi.waitFor(() => expect(calls).toEqual(["update emotion"]));
  });
});
