// =============================================================================
// One generateContent call to Gemini over plain HTTP, returning the answer's
// text. The key lives in the GEMINI_API_KEY secret and never leaves the server.
//
// Errors are mapped as mgr-ask maps them, for the same reasons: a model's 429
// is not this rep's allowance, and an unknown model or a refused key means the
// feature is off rather than broken.
// =============================================================================

import { HttpError } from "../_shared/client.ts";

/** The model mgr-ask uses; GEMINI_MODEL picks another for both without a deploy. */
export const DEFAULT_MODEL = "gemini-3.5-flash-lite";

/** Photos take longer to read than a question; the whole function may run 150 s. */
const TIMEOUT_MS = 45_000;

export type Generate = (request: unknown) => Promise<string | undefined>;

export function gemini(
  key: string,
  model: string,
  fetchFn: typeof fetch = fetch,
  timeoutMs = TIMEOUT_MS,
): Generate {
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
  return async (request) => {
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
        console.error(`gemini ${response.status}: ${detail}`);
        if (response.status === 429) throw new HttpError(502, "the AI is busy, try again in a minute");
        if (response.status === 404) throw new HttpError(503, `the AI model ${model} is not available`);
        if (response.status === 400 && /API key/i.test(detail)) {
          throw new HttpError(503, "the AI key is not valid");
        }
        throw new HttpError(502, `the AI answered ${response.status}`);
      }

      let body: { candidates?: { content?: { parts?: { text?: string }[] } }[] };
      try {
        body = await response.json();
      } catch {
        if (deadline.signal.aborted) throw new HttpError(504, "the AI took too long to answer");
        throw new HttpError(502, "the AI sent something that is not JSON");
      }
      // A thinking model may send its thoughts as parts of their own; the answer is the text.
      return body.candidates?.[0]?.content?.parts?.map((p) => p.text ?? "").join("") || undefined;
    } finally {
      clearTimeout(timer);
    }
  };
}
