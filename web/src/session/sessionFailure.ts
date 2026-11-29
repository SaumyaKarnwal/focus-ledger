/**
 * Called with a failed call's error. It returns true when the session ended
 * and the app took over (sign in again); the page then shows nothing.
 */
export type OnSessionFailure = (reason: unknown) => boolean;

/** The text of an error for a page's alert. */
export function errorText(reason: unknown): string {
  return reason instanceof Error ? reason.message : String(reason);
}
