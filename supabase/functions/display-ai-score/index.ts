// =============================================================================
// eSales SFA — Chấm trưng bày bằng AI
//
// POST /display-ai-score
//   { "visitId", "programId", "levelId", "language": "vi" | "en",
//     "photos": [{ "mimeType": "image/jpeg", "data": "<base64>" }] }
//   → { "id", "countedFaces", "achieved", "confidence", "summary", "issues" }
//
// The rep has photographed a display and asks for a second opinion before
// scoring it. The photos come in the request, since they are uploaded only when
// the audit is sent; the standard comes from the database, for this visit's
// outlet at its level (ai_display_score_take), which also counts the rep's
// daily allowance. The answer is recorded by the server under the returned id,
// which the audit may then carry; the rep's own count and verdict are still the
// ones recorded and paid on.
//
// 503 when no model key is set or the model refuses it, 429 once today's
// scorings are used up, 403 for a visit or programme that is not the rep's to
// score, 400 for photos that will not do, 502 or 504 when the model is busy,
// fails, answers nonsense or is too slow.
// =============================================================================

import { handler, HttpError, json, unwrap } from "../_shared/client.ts";
import { DEFAULT_MODEL, gemini } from "./gemini.ts";
import { NoScore, parse, photosFrom, request, type Score, type Standard } from "./scoring.ts";

interface Body {
  visitId?: unknown;
  programId?: unknown;
  levelId?: unknown;
  language?: unknown;
  photos?: unknown;
}

Deno.serve(handler(async (req, db) => {
  if (req.method !== "POST") throw new HttpError(405, "POST only");

  const key = Deno.env.get("GEMINI_API_KEY");
  if (!key) throw new HttpError(503, "chấm bằng AI chưa được bật");

  const body = await req.json().catch(() => ({})) as Body;
  const ids = [body.visitId, body.programId, body.levelId];
  if (!ids.every((id) => typeof id === "string" && id.length > 0)) {
    throw new HttpError(400, "visitId, programId and levelId are required");
  }
  const photos = photosFrom(body.photos);
  if (typeof photos === "string") throw new HttpError(400, photos);
  const language = body.language === "en" ? "en" : "vi";

  const taken = await db.rpc("ai_display_score_take", {
    p_visit_id: body.visitId,
    p_program_id: body.programId,
    p_level_id: body.levelId,
    p_photos: photos.length,
  });
  if (taken.error?.code === "AID01") throw new HttpError(429, taken.error.message);
  if (taken.error?.code === "P0001") throw new HttpError(403, taken.error.message);
  const { id, ...standard } = unwrap(taken) as Standard & { id: string };

  const model = Deno.env.get("GEMINI_MODEL") || DEFAULT_MODEL;
  const started = Date.now();
  const outcome = await gemini(key, model)(request(standard, photos, language))
    .then(parse)
    .then((s) => ({ ok: true as const, s }), (e: unknown) => ({ ok: false as const, e }));

  // What came back, or that nothing did. Its own error is not checked: a lost
  // record must not cost the rep their answer.
  await db.rpc("ai_display_score_done", {
    p_id: id,
    p_result: outcome.ok ? record(outcome.s, model, Date.now() - started) : {
      ok: false,
      model,
      took_ms: Date.now() - started,
    },
  });

  if (!outcome.ok) {
    throw outcome.e instanceof NoScore ? new HttpError(502, outcome.e.message) : outcome.e;
  }
  return json({ id, ...outcome.s });
}));

function record(s: Score, model: string, tookMs: number) {
  return {
    ok: true,
    model,
    took_ms: tookMs,
    counted_faces: s.countedFaces,
    achieved: s.achieved,
    confidence: s.confidence,
    summary: s.summary,
    issues: s.issues,
  };
}
