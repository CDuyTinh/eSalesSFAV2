// deno test supabase/functions/mgr-ask
import { assertEquals, assertMatch, assertRejects } from "jsr:@std/assert@1";
import {
  answer,
  type CallModel,
  type Content,
  MAX_ROUNDS,
  type ModelRequest,
  NoAnswer,
  type RunTool,
} from "./agent.ts";
import { dayArg, LIST_LIMIT, monthArg, trim } from "./tools.ts";

const TODAY = "2026-12-09";
const TOOLS = [{ name: "team_overview", description: "the team's day" }];

/** A model that replies with these turns in order, and keeps what it was sent. */
function scripted(...turns: (Content | null)[]): CallModel & { sent: ModelRequest[] } {
  const sent: ModelRequest[] = [];
  const call = (request: ModelRequest) => {
    // A copy: the loop goes on adding to the same list.
    sent.push(structuredClone(request));
    return Promise.resolve(turns.shift() ?? null);
  };
  return Object.assign(call, { sent });
}

const say = (text: string): Content => ({ role: "model", parts: [{ text }] });

const overview: RunTool = (name, args) =>
  Promise.resolve({
    result: { today: { revenue: 12_500_000 } },
    source: { tool: name, date: (args.date as string) ?? TODAY },
  });

Deno.test("a question the model answers without figures", async () => {
  const model = scripted(say("Tôi chỉ trả lời về số liệu của nhóm."));

  const result = await answer("Thời tiết hôm nay?", TODAY, model, overview, TOOLS);

  assertEquals(result, { text: "Tôi chỉ trả lời về số liệu của nhóm.", sources: [] });
  assertMatch(model.sent[0].systemInstruction.parts[0].text!, /Wednesday 2026-12-09/);
  assertEquals(model.sent[0].contents, [{ role: "user", parts: [{ text: "Thời tiết hôm nay?" }] }]);
});

Deno.test("the figures the model asks for go back to it, and the answer names them", async () => {
  const call: Content = {
    role: "model",
    parts: [{
      functionCall: { name: "team_overview", args: {}, id: "c1" },
      thoughtSignature: "sig-1",
    }],
  };
  const model = scripted(call, say("Hôm nay nhóm bán 12,5 triệu đ."));

  const result = await answer("Doanh số hôm nay?", TODAY, model, overview, TOOLS);

  assertEquals(result.text, "Hôm nay nhóm bán 12,5 triệu đ.");
  assertEquals(result.sources, [{ tool: "team_overview", date: TODAY }]);
  const [, modelTurn, toolTurn] = model.sent[1].contents;
  // The model's turn goes back as it came, its signature with it.
  assertEquals(modelTurn, call);
  assertEquals(toolTurn, {
    role: "user",
    parts: [{
      functionResponse: {
        name: "team_overview",
        id: "c1",
        response: { result: { today: { revenue: 12_500_000 } } },
      },
    }],
  });
});

Deno.test("several calls in one turn are all answered, and a source is named once", async () => {
  const model = scripted(
    {
      role: "model",
      parts: [
        { functionCall: { name: "team_overview", args: { date: "2026-12-08" } } },
        { functionCall: { name: "team_overview", args: { date: "2026-12-08" } } },
        { functionCall: { name: "team_overview", args: {} } },
      ],
    },
    say("So với hôm qua…"),
  );

  const result = await answer("Hôm nay so với hôm qua?", TODAY, model, overview, TOOLS);

  assertEquals(model.sent[1].contents[2].parts.length, 3);
  assertEquals(result.sources, [
    { tool: "team_overview", date: "2026-12-08" },
    { tool: "team_overview", date: TODAY },
  ]);
});

Deno.test("a tool that fails tells the model why, instead of failing the question", async () => {
  const failing: RunTool = () => Promise.reject(new Error("there are no figures for 2019-01-01"));
  const model = scripted(
    { role: "model", parts: [{ functionCall: { name: "team_overview", args: { date: "2019-01-01" } } }] },
    say("Không có số liệu cho ngày đó."),
  );

  const result = await answer("Doanh số 1/1/2019?", TODAY, model, failing, TOOLS);

  assertEquals(model.sent[1].contents[2].parts[0].functionResponse?.response, {
    error: "there are no figures for 2019-01-01",
  });
  assertEquals(result, { text: "Không có số liệu cho ngày đó.", sources: [] });
});

Deno.test("the model's reasoning is not part of the answer", async () => {
  const model = scripted({
    role: "model",
    parts: [{ text: "Let me think about revenue…", thought: true }, { text: "Nhóm bán 12,5 triệu đ." }],
  });

  const result = await answer("Doanh số?", TODAY, model, overview, TOOLS);

  assertEquals(result.text, "Nhóm bán 12,5 triệu đ.");
});

Deno.test("the last round may not call tools, and a model that still does has no answer", async () => {
  const asking: Content = {
    role: "model",
    parts: [{ functionCall: { name: "team_overview", args: {} } }],
  };
  const model = scripted(...Array.from({ length: MAX_ROUNDS }, () => structuredClone(asking)));

  await assertRejects(() => answer("?", TODAY, model, overview, TOOLS), NoAnswer);

  assertEquals(model.sent.length, MAX_ROUNDS);
  assertEquals(model.sent.map((r) => r.toolConfig.functionCallingConfig.mode), [
    ...Array(MAX_ROUNDS - 1).fill("AUTO"),
    "NONE",
  ]);
});

Deno.test("no turn, or an empty one, is no answer", async () => {
  await assertRejects(() => answer("?", TODAY, scripted(null), overview, TOOLS), NoAnswer);
  await assertRejects(() => answer("?", TODAY, scripted(say("  ")), overview, TOOLS), NoAnswer);
});

Deno.test("days: today when left out, refused when not real or far off", () => {
  assertEquals(dayArg(undefined, TODAY), TODAY);
  assertEquals(dayArg("2026-11-30", TODAY), "2026-11-30");
  for (const wrong of ["2026-02-30", "2026-13-01", "9/12/2026", 20261209]) {
    let refused = false;
    try {
      dayArg(wrong, TODAY);
    } catch {
      refused = true;
    }
    assertEquals(refused, true, `${wrong} should be refused`);
  }
  let farOff = "";
  try {
    dayArg("2019-12-31", TODAY);
  } catch (e) {
    farOff = (e as Error).message;
  }
  assertEquals(farOff, "there are no figures for 2019-12-31");
});

Deno.test("months: this month when left out, the first day of the one asked for", () => {
  assertEquals(monthArg(undefined, TODAY), "2026-12-01");
  assertEquals(monthArg("2026-11", TODAY), "2026-11-01");
  assertEquals(monthArg("2026-11-17", TODAY), "2026-11-01");
});

Deno.test("reports lose ids and links, and a long list says how long it was", () => {
  const rows = Array.from({ length: LIST_LIMIT + 5 }, (_, i) => ({ id: `r${i}`, name: `KH ${i}` }));

  const trimmed = trim({
    members: [{ id: "s1", code: "NVBH01", name: "An", avatar_url: "https://x" }],
    customers: rows,
    salesperson_id: "s1",
  }) as Record<string, unknown>;

  assertEquals(trimmed.members, [{ code: "NVBH01", name: "An" }]);
  assertEquals(trimmed.salesperson_id, undefined);
  const customers = trimmed.customers as { first: unknown[]; total_count: number };
  assertEquals(customers.first.length, LIST_LIMIT);
  assertEquals(customers.total_count, LIST_LIMIT + 5);
  assertEquals(customers.first[0], { name: "KH 0" });
});
