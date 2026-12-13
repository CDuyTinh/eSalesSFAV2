// =============================================================================
// The model behind mgr-ask: Gemini's generateContent, called over plain HTTP.
// The key lives in the GEMINI_API_KEY secret and never leaves the server.
// =============================================================================

import { HttpError } from "../_shared/client.ts";
import type { CallModel, Content } from "./agent.ts";

/** Stable, quick, cheap, and it calls functions. GEMINI_MODEL picks another without a deploy. */
export const DEFAULT_MODEL = "gemini-3.5-flash-lite";

/** A turn longer than this is given up on; the whole function may run 150 s. */
const TURN_TIMEOUT_MS = 25_000;

export function gemini(
  key: string,
  model: string,
  fetchFn: typeof fetch = fetch,
  timeoutMs = TURN_TIMEOUT_MS,
): CallModel {
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
  return async (request) => {
    // A timer of our own, cleared as soon as the turn is read: AbortSignal.timeout
    // would keep one running for the full time after every answer.
    const deadline = new AbortController();
    const timer = setTimeout(() => deadline.abort(), timeoutMs);
    try {
      let response: Response;
      try {
        response = await fetchFn(url, {
          method: "POST",
          headers: { "Content-Type": "application/json", "x-goog-api-key": key },
          body: JSON.stringify(request),
          signal: deadline.signal,
        });
      } catch {
        if (deadline.signal.aborted) throw new HttpError(504, "the AI took too long to answer");
        throw new HttpError(502, "the AI could not be reached");
      }

      if (!response.ok) {
        const detail = (await response.text()).slice(0, 300);
        // The caller learns what kind of trouble it is; the logs keep the detail.
        console.error(`gemini ${response.status}: ${detail}`);
        // Not 429: to the app that means the manager's own questions are used up.
        if (response.status === 429) throw new HttpError(502, "the AI is busy, try again in a minute");
        if (response.status === 404) throw new HttpError(503, `the AI model ${model} is not available`);
        if (response.status === 400 && /API key/i.test(detail)) {
          throw new HttpError(503, "the AI key is not valid");
        }
        throw new HttpError(502, `the AI answered ${response.status}`);
      }

      let body: { candidates?: { content?: Content }[] };
      try {
        body = await response.json();
      } catch {
        if (deadline.signal.aborted) throw new HttpError(504, "the AI took too long to answer");
        throw new HttpError(502, "the AI sent something that is not JSON");
      }
      return body.candidates?.[0]?.content ?? null;
    } finally {
      clearTimeout(timer);
    }
  };
}
