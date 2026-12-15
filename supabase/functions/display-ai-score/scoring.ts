// =============================================================================
// What the model is asked, and what is accepted back.
//
// The standard comes from the database (ai_display_score_take), the photos from
// the rep. The model answers in a fixed JSON shape (responseSchema), and the
// answer is checked again here: a count that is not a whole number, a verdict
// that is not a yes or no, or a confidence outside the three words is no answer.
// =============================================================================

/** The level's standard, as ai_display_score_take returns it. */
export interface Standard {
  program_name: string;
  specification: string | null;
  level_name: string;
  required_faces: number;
  required_items: {
    product_code: string;
    product_name: string;
    qty: number;
    unit_name: string;
    is_required: boolean;
  }[];
}

/** One photo from the rep, as the app sends it. */
export interface Photo {
  mimeType: string;
  data: string;
}

/** The model's answer, once it has passed the checks below. */
export interface Score {
  countedFaces: number;
  achieved: boolean;
  confidence: "low" | "medium" | "high";
  summary: string;
  issues: string[];
}

export class NoScore extends Error {}

export const MAX_PHOTOS = 6;

/** Base64 of one photo; the app sends them at 1024 px, well under this. */
export const MAX_PHOTO_CHARS = 2_000_000;

const CONFIDENCE = ["low", "medium", "high"] as const;

/** Gemini's responseSchema: the shape of the answer, enforced by the model. */
export const RESPONSE_SCHEMA = {
  type: "OBJECT",
  properties: {
    counted_faces: { type: "INTEGER", description: "Facings of the level's products seen across the photos." },
    achieved: { type: "BOOLEAN", description: "Whether the display meets the level's standard." },
    confidence: { type: "STRING", enum: [...CONFIDENCE] },
    summary: { type: "STRING", description: "One or two sentences for the sales rep." },
    issues: { type: "ARRAY", items: { type: "STRING" }, description: "What falls short, if anything." },
  },
  required: ["counted_faces", "achieved", "confidence", "summary", "issues"],
};

/**
 * What the model is told: what a facing is, what this level asks for, that it
 * judges the photos and nothing else, and which language the rep reads.
 */
export function instruction(language: "vi" | "en"): string {
  const words = language === "en" ? "English" : "Vietnamese";
  return [
    "You check retail shelf displays for a sales rep standing in front of the shelf.",
    "A facing is one product unit whose front faces the shopper, in the front row.",
    "Count the facings of the level's products across all photos, counting a facing",
    "seen in two overlapping photos once. Do not count products the level does not name.",
    "Decide whether the display meets the level: enough facings, every required product",
    "present, and the specification followed. If the photos are blurred, too far away,",
    "or do not show a shelf, say so, lower your confidence, and do not guess a high count.",
    `Write the summary and the issues in ${words}, short, for the rep to read on a phone.`,
  ].join(" ");
}

/** The text that goes with the photos: the standard, item by item. */
export function standardText(s: Standard, photos: number): string {
  const lines = [
    `Programme: ${s.program_name}`,
    `Level: ${s.level_name}, requires ${s.required_faces} facings in total.`,
  ];
  if (s.specification?.trim()) lines.push(`Specification: ${s.specification.trim()}`);
  if (s.required_items.length > 0) {
    lines.push("Products this level wants on the shelf:");
    for (const item of s.required_items) {
      const need = item.is_required ? "required" : "optional, may make up the count";
      lines.push(`- ${item.product_name} (${item.product_code}): ${item.qty} ${item.unit_name}, ${need}`);
    }
  }
  lines.push(`The ${photos} photo(s) below are of this outlet's display, taken just now.`);
  return lines.join("\n");
}

/** The request for generateContent: the instruction, the standard, the photos, and the answer's shape. */
export function request(s: Standard, photos: Photo[], language: "vi" | "en") {
  return {
    systemInstruction: { parts: [{ text: instruction(language) }] },
    contents: [{
      role: "user",
      parts: [
        { text: standardText(s, photos.length) },
        ...photos.map((p) => ({ inlineData: { mimeType: p.mimeType, data: p.data } })),
      ],
    }],
    generationConfig: {
      temperature: 0,
      responseMimeType: "application/json",
      responseSchema: RESPONSE_SCHEMA,
    },
  };
}

/** The model's text, read as a score, or NoScore saying what was wrong with it. */
export function parse(text: string | undefined): Score {
  if (!text) throw new NoScore("the AI gave no answer");
  let raw: Record<string, unknown>;
  try {
    raw = JSON.parse(text);
  } catch {
    throw new NoScore("the AI's answer was not JSON");
  }
  const faces = raw.counted_faces;
  if (typeof faces !== "number" || !Number.isInteger(faces) || faces < 0 || faces > 10_000) {
    throw new NoScore("the AI's count was not a number of facings");
  }
  if (typeof raw.achieved !== "boolean") throw new NoScore("the AI gave no verdict");
  const confidence = CONFIDENCE.find((c) => c === raw.confidence);
  if (!confidence) throw new NoScore("the AI gave no confidence");
  const summary = typeof raw.summary === "string" ? raw.summary.trim().slice(0, 600) : "";
  const issues = Array.isArray(raw.issues)
    ? raw.issues.filter((i): i is string => typeof i === "string" && i.trim() !== "").map((i) => i.trim()).slice(0, 8)
    : [];
  return { countedFaces: faces, achieved: raw.achieved, confidence, summary, issues };
}

/** The photos from the request body, or the reason they will not do. */
export function photosFrom(value: unknown): Photo[] | string {
  if (!Array.isArray(value) || value.length === 0) return "at least one photo is needed";
  if (value.length > MAX_PHOTOS) return `at most ${MAX_PHOTOS} photos`;
  const photos: Photo[] = [];
  for (const p of value) {
    const mimeType = (p as Photo)?.mimeType;
    const data = (p as Photo)?.data;
    if (mimeType !== "image/jpeg" && mimeType !== "image/png") return "photos must be JPEG or PNG";
    if (typeof data !== "string" || data.length === 0 || data.length > MAX_PHOTO_CHARS) {
      return "a photo is empty or too large";
    }
    photos.push({ mimeType, data });
  }
  return photos;
}
