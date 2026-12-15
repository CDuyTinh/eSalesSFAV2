import { assert, assertEquals, assertStringIncludes, assertThrows } from "jsr:@std/assert@1";
import { HttpError } from "../_shared/client.ts";
import { gemini } from "./gemini.ts";
import { instruction, MAX_PHOTOS, NoScore, parse, photosFrom, request, type Standard, standardText } from "./scoring.ts";

const standard: Standard = {
  program_name: "Trưng bày nước ngọt Tết",
  specification: "Kệ đầu quầy, nhãn quay ra ngoài",
  level_name: "Mức B",
  required_faces: 12,
  required_items: [
    { product_code: "NGK001", product_name: "Cola 330ml", qty: 8, unit_name: "Mặt", is_required: true },
    { product_code: "NGK002", product_name: "Cam 330ml", qty: 4, unit_name: "Mặt", is_required: false },
  ],
};

const photo = { mimeType: "image/jpeg", data: "AAAA" };

Deno.test("the standard is spelled out item by item, required or not", () => {
  const text = standardText(standard, 2);
  assertStringIncludes(text, "requires 12 facings");
  assertStringIncludes(text, "Cola 330ml (NGK001): 8 Mặt, required");
  assertStringIncludes(text, "Cam 330ml (NGK002): 4 Mặt, optional");
  assertStringIncludes(text, "Kệ đầu quầy");
  assertStringIncludes(text, "The 2 photo(s)");
});

Deno.test("the request carries every photo, a fixed answer shape and the rep's language", () => {
  const body = request(standard, [photo, photo], "en");
  const parts = body.contents[0].parts;
  assertEquals(parts.length, 3);
  assertEquals(parts.filter((p) => "inlineData" in p).length, 2);
  assertEquals(body.generationConfig.responseMimeType, "application/json");
  assertEquals(body.generationConfig.temperature, 0);
  assertStringIncludes(body.systemInstruction.parts[0].text, "in English");
  assertStringIncludes(instruction("vi"), "in Vietnamese");
});

Deno.test("an answer in the agreed shape becomes a score", () => {
  const score = parse(JSON.stringify({
    counted_faces: 11,
    achieved: false,
    confidence: "high",
    summary: "  Thiếu một mặt Cola.  ",
    issues: ["Thiếu 1 mặt Cola", "", 3, " Nhãn Cam quay vào trong "],
  }));
  assertEquals(score, {
    countedFaces: 11,
    achieved: false,
    confidence: "high",
    summary: "Thiếu một mặt Cola.",
    issues: ["Thiếu 1 mặt Cola", "Nhãn Cam quay vào trong"],
  });
});

Deno.test("an answer that is not a score is refused, saying why", () => {
  const cases: [string | undefined, string][] = [
    [undefined, "no answer"],
    ["not json", "not JSON"],
    [JSON.stringify({ counted_faces: 2.5, achieved: true, confidence: "low" }), "number of facings"],
    [JSON.stringify({ counted_faces: -1, achieved: true, confidence: "low" }), "number of facings"],
    [JSON.stringify({ counted_faces: 3, achieved: "yes", confidence: "low" }), "verdict"],
    [JSON.stringify({ counted_faces: 3, achieved: true, confidence: "sure" }), "confidence"],
  ];
  for (const [text, why] of cases) {
    const e = assertThrows(() => parse(text), NoScore);
    assertStringIncludes(e.message, why);
  }
});

Deno.test("photos are one to six JPEGs or PNGs, none empty or oversized", () => {
  assertEquals(photosFrom([photo]), [photo]);
  assertStringIncludes(photosFrom([]) as string, "at least one");
  assertStringIncludes(photosFrom(Array(MAX_PHOTOS + 1).fill(photo)) as string, "at most");
  assertStringIncludes(photosFrom([{ mimeType: "image/gif", data: "AA" }]) as string, "JPEG or PNG");
  assertStringIncludes(photosFrom([{ mimeType: "image/jpeg", data: "" }]) as string, "empty or too large");
  assertStringIncludes(photosFrom("photos") as string, "at least one");
});

/** A fetch that answers once with [status] and [body]. */
function answering(status: number, body: unknown): typeof fetch {
  return () => Promise.resolve(new Response(typeof body === "string" ? body : JSON.stringify(body), { status }));
}

Deno.test("the model's text is what comes back, thoughts and all joined", async () => {
  const generate = gemini("k", "m", answering(200, {
    candidates: [{ content: { parts: [{ text: '{"counted_faces":' }, { text: "12}" }] } }],
  }));
  assertEquals(await generate({}), '{"counted_faces":12}');
});

Deno.test("the model's troubles reach the app as what they mean for it", async () => {
  const cases: [number, string, number][] = [
    [429, "quota", 502],
    [404, "no such model", 503],
    [400, "API key not valid", 503],
    [500, "oops", 502],
  ];
  for (const [status, body, expected] of cases) {
    const e = await gemini("k", "m", answering(status, body))({}).catch((e) => e);
    assert(e instanceof HttpError);
    assertEquals(e.status, expected);
  }
});

Deno.test("a model that does not answer in time is given up on", async () => {
  const hanging: typeof fetch = (_url, init) =>
    new Promise((_resolve, reject) => init?.signal?.addEventListener("abort", () => reject(new Error("aborted"))));
  const e = await gemini("k", "m", hanging, 10)({}).catch((e) => e);
  assert(e instanceof HttpError);
  assertEquals(e.status, 504);
});
