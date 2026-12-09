// =============================================================================
// eSalesManager — Hỏi nhanh
//
// POST /mgr-ask   { "question": "Doanh số nhóm hôm nay?" }
//   → { "answer": "…", "sources": [{ "tool": "team_overview", "date": "2026-12-09" }] }
//
// A manager asks about their team in plain words; a model answers from the
// team's figures, which it reads through tools (tools.ts) running as the
// caller, so it sees what this manager sees in the app and can change nothing.
// Each manager has 30 questions a day (ai_question_take), and every question is
// recorded with the tools its answer used.
//
// 503 when no model key is set or the model refuses it, 429 once today's
// questions are used up, 403 for a rep, 502 or 504 when the model is busy,
// fails or is too slow.
// =============================================================================

import { handler, HttpError, json, unwrap } from "../_shared/client.ts";
import { answer, NoAnswer } from "./agent.ts";
import { DEFAULT_MODEL, gemini } from "./gemini.ts";
import { DECLARATIONS, toolsFor } from "./tools.ts";

const MAX_QUESTION = 300;

Deno.serve(handler(async (req, db) => {
  if (req.method !== "POST") throw new HttpError(405, "POST only");

  const key = Deno.env.get("GEMINI_API_KEY");
  if (!key) throw new HttpError(503, "hỏi nhanh chưa được bật");

  const body = await req.json().catch(() => ({})) as { question?: unknown };
  const question = typeof body.question === "string" ? body.question.trim() : "";
  if (question.length === 0 || question.length > MAX_QUESTION) {
    throw new HttpError(400, `question must be 1 to ${MAX_QUESTION} characters`);
  }

  const taken = await db.rpc("ai_question_take", { p_question: question });
  if (taken.error?.code === "AIQ01") throw new HttpError(429, taken.error.message);
  if (taken.error?.code === "P0001") throw new HttpError(403, taken.error.message);
  const id = unwrap(taken) as string;

  const today = vietnamToday();
  const started = Date.now();
  const outcome = await answer(
    question,
    today,
    gemini(key, Deno.env.get("GEMINI_MODEL") || DEFAULT_MODEL),
    toolsFor(db, today),
    DECLARATIONS,
  ).then((a) => ({ ok: true as const, a }), (e: unknown) => ({ ok: false as const, e }));

  // How it went, answered or not. Its own error is not checked: a lost note must
  // not cost the manager their answer.
  await db.rpc("ai_question_done", {
    p_id: id,
    p_tools: outcome.ok ? outcome.a.sources.map((s) => s.tool) : null,
    p_answered: outcome.ok,
    p_took_ms: Date.now() - started,
  });

  if (!outcome.ok) {
    throw outcome.e instanceof NoAnswer ? new HttpError(502, outcome.e.message) : outcome.e;
  }
  return json({ answer: outcome.a.text, sources: outcome.a.sources });
}));

function vietnamToday(): string {
  // en-CA writes dates as YYYY-MM-DD.
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Ho_Chi_Minh" }).format(new Date());
}
