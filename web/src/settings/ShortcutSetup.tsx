import { timestampDate } from "@bufbuild/protobuf/wkt";
import { withRetry } from "../api/retry";
import { errorText, type OnSessionFailure } from "../session/sessionFailure";
import { useEffect, useState } from "react";
import type { Ledger } from "../api/ledger";
import { newRequestId } from "../api/requestId";
import type { ShortcutTokenPb } from "../gen/focusledger/v1/model_pb";
import { formatShortDate } from "../ledger/period";
import { EMOTION_NAMES, EMOTIONS } from "../episodes/episodeModel";

const PATH = "/shortcut/v1/episodes";

/**
 * The iOS Shortcut setup (flag "shortcut_token"): make a token, copy it once,
 * and follow the steps. The token can only start and end episodes.
 */
export function ShortcutSetup({
  client,
  timeZone,
  retryDelaysMs,
  onSessionFailure,
}: {
  client: Ledger;
  timeZone: string;
  retryDelaysMs?: readonly number[];
  onSessionFailure?: OnSessionFailure;
}) {
  const [token, setToken] = useState<ShortcutTokenPb | null>();
  const [secret, setSecret] = useState<string>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const [copied, setCopied] = useState(false);
  const address = `${window.location.origin}${PATH}`;

  useEffect(() => {
    let current = true;
    withRetry(() => client.getShortcutToken({}), retryDelaysMs).then(
      (response) => current && setToken(response.shortcutToken ?? null),
      (reason: unknown) =>
        current && !onSessionFailure?.(reason) && setError(errorText(reason)),
    );
    return () => {
      current = false;
    };
  }, [client, retryDelaysMs, onSessionFailure]);

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    setError(undefined);
    try {
      await action();
    } catch (reason) {
      if (!onSessionFailure?.(reason)) setError(errorText(reason));
    } finally {
      setBusy(false);
    }
  };

  const make = () =>
    run(async () => {
      const request = { requestId: newRequestId() };
      const response = await withRetry(
        () => client.createShortcutToken(request),
        retryDelaysMs,
      );
      setToken(response.shortcutToken ?? null);
      setSecret(response.secret || undefined);
      setCopied(false);
    });

  const revoke = () =>
    run(async () => {
      await client.revokeShortcutToken({});
      setToken(null);
      setSecret(undefined);
    });

  const copy = (text: string) =>
    void navigator.clipboard?.writeText(text).then(() => setCopied(true));

  const emotions = EMOTIONS.map((emotion) =>
    EMOTION_NAMES[emotion].toLowerCase(),
  ).join(", ");

  return (
    <section
      className="settings-card shortcut"
      aria-labelledby="settings-shortcut"
    >
      <div className="settings-card-head">
        <h2 id="settings-shortcut">iPhone Shortcut</h2>
        <p>
          Log an episode with a double tap on the back of the phone. The token
          can only start and end episodes.
        </p>
      </div>
      {error && (
        <p className="alert" role="alert">
          {error}
        </p>
      )}
      <div className="shortcut-status">
        <span>
          {token === undefined
            ? "Loading…"
            : token
              ? `Token made ${token.createdAt ? formatShortDate(timestampDate(token.createdAt), timeZone) : ""}`
              : "No token yet."}
        </span>
        <span className="shortcut-actions">
          <button
            type="button"
            className="shortcut-button"
            disabled={busy}
            onClick={() => void make()}
          >
            {token ? "Make a new token" : "Make a token"}
          </button>
          {token && (
            <button
              type="button"
              className="shortcut-button shortcut-quiet"
              disabled={busy}
              onClick={() => void revoke()}
            >
              Revoke
            </button>
          )}
        </span>
      </div>
      {secret && (
        <div className="shortcut-secret">
          <p>
            Copy the token now. It shows only once. A new token replaces this
            one.
          </p>
          <code>{secret}</code>
          <button
            type="button"
            className="shortcut-button"
            onClick={() => copy(secret)}
          >
            {copied ? "Copied" : "Copy token"}
          </button>
        </div>
      )}
      <ol className="shortcut-steps">
        <li>Open the Shortcuts app and make a new shortcut.</li>
        <li>
          Add <b>Choose from Menu</b> with the items {emotions}, and{" "}
          <i>It passed</i>.
        </li>
        <li>
          Under each emotion, add <b>Dictate Text</b>. Then add{" "}
          <b>Get Contents of URL</b>:
          <ul>
            <li>
              URL <code>{address}</code>
            </li>
            <li>Method POST</li>
            <li>
              Header <code>Authorization</code> ={" "}
              <code>Bearer {secret ?? "<your token>"}</code>
            </li>
            <li>
              Request Body JSON: <code>emotion</code> = the emotion,{" "}
              <code>note</code> = Dictated Text
            </li>
          </ul>
        </li>
        <li>
          Under <i>It passed</i>, add <b>Get Contents of URL</b> with the URL{" "}
          <code>{address}/end</code>, method POST, and the same header.
        </li>
        <li>
          After the menu, add <b>Show Notification</b> with the Contents of URL.
        </li>
        <li>
          Open Settings › Accessibility › Touch › Back Tap › Double Tap, and
          choose the shortcut.
        </li>
      </ol>
    </section>
  );
}
