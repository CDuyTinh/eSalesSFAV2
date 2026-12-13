// deno test supabase/functions/mgr-ask
import { assertEquals, assertRejects } from "jsr:@std/assert@1";
import { HttpError } from "../_shared/client.ts";
import type { Content, ModelRequest } from "./agent.ts";
import { gemini } from "./gemini.ts";

const REQUEST: ModelRequest = {
  systemInstruction: { parts: [{ text: "rules" }] },
  contents: [{ role: "user", parts: [{ text: "Doanh số?" }] }],
  tools: [{ functionDeclarations: [] }],
  toolConfig: { functionCallingConfig: { mode: "AUTO" } },
  generationConfig: { temperature: 0.2, maxOutputTokens: 2048 },
};

/** A fetch that answers with [status] and [body], and keeps what it was asked. */
function server(status: number, body: unknown) {
  const asked: { url: string; init: RequestInit }[] = [];
  const fetchFn = (url: string | URL | Request, init?: RequestInit) => {
    asked.push({ url: String(url), init: init ?? {} });
    return Promise.resolve(new Response(JSON.stringify(body), { status }));
  };
  return { asked, fetchFn: fetchFn as typeof fetch };
}

Deno.test("the key goes in a header, never in the address, and the model's turn comes back", async () => {
  const turn: Content = { role: "model", parts: [{ text: "48,6 triệu đ." }] };
  const { asked, fetchFn } = server(200, { candidates: [{ content: turn }] });

  const reply = await gemini("secret-key", "gemini-test", fetchFn)(REQUEST);

  assertEquals(reply, turn);
  assertEquals(
    asked[0].url,
    "https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent",
  );
  assertEquals(new Headers(asked[0].init.headers).get("x-goog-api-key"), "secret-key");
  assertEquals(JSON.parse(String(asked[0].init.body)), REQUEST);
});

Deno.test("no candidate, as when an answer is blocked, is no turn", async () => {
  const { fetchFn } = server(200, { promptFeedback: { blockReason: "SAFETY" } });

  assertEquals(await gemini("k", "m", fetchFn)(REQUEST), null);
});

Deno.test("the model's troubles reach the app as statuses it words differently", async () => {
  const cases: [number, unknown, number][] = [
    // Busy is not 429, which the app reads as the manager's own questions used up.
    [429, { error: { message: "Resource exhausted" } }, 502],
    [404, { error: { message: "models/m is not found" } }, 503],
    [400, { error: { message: "API key not valid. Please pass a valid API key." } }, 503],
    [400, { error: { message: "Invalid JSON payload" } }, 502],
    [500, { error: { message: "Internal error" } }, 502],
  ];
  for (const [status, body, expected] of cases) {
    const { fetchFn } = server(status, body);
    const error = await assertRejects(() => gemini("k", "m", fetchFn)(REQUEST), HttpError);
    assertEquals(error.status, expected, `${status} ${JSON.stringify(body)}`);
  }
});

Deno.test("a turn that takes too long is given up on, and no connection is told apart", async () => {
  const hanging = ((_url: string | URL | Request, init?: RequestInit) =>
    new Promise<Response>((_, reject) => {
      init?.signal?.addEventListener("abort", () => reject(new DOMException("aborted", "AbortError")));
    })) as typeof fetch;
  const offline = (() => Promise.reject(new TypeError("dns error"))) as typeof fetch;

  const slow = await assertRejects(() => gemini("k", "m", hanging, 10)(REQUEST), HttpError);
  const unreachable = await assertRejects(() => gemini("k", "m", offline)(REQUEST), HttpError);

  assertEquals([slow.status, unreachable.status], [504, 502]);
});
