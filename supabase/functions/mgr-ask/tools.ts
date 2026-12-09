// =============================================================================
// The tools mgr-ask offers the model: the team's figures, read through the
// same database functions as the app's own screens, with the caller's JWT. So
// the model sees exactly what this manager may see in the app, and nothing it
// can call writes anything.
// =============================================================================

import type { SupabaseClient } from "jsr:@supabase/supabase-js@2";
import type { FunctionDeclaration, RunTool } from "./agent.ts";

const DAY = {
  type: "string",
  description: "A day, YYYY-MM-DD. Leave it out for today.",
};

export const DECLARATIONS: FunctionDeclaration[] = [
  {
    name: "team_overview",
    description:
      "The team's figures for one day and for that day's month. For the day: revenue, orders, " +
      "visits done against planned, SKUs per order, reps who were active. For the month: revenue " +
      "and its target, orders and their target, visits, SKUs per order, visits per order, new " +
      "customers. For each rep: the day's revenue, orders, visits done and planned, and the " +
      "month's revenue, orders and revenue target. Also daily revenue for that week, the week " +
      "before and the month.",
    parameters: { type: "object", properties: { date: DAY } },
  },
  {
    name: "team_visits",
    description:
      "The team's visits to customers on one day: totals (planned, visited, unplanned, visits " +
      "with an order, without, closed shops, order amount); for each rep, visits planned and " +
      "done, visits with an order, order amount, first check-in and last check-out; and the " +
      "visits themselves (rep, customer, status, check-in time, minutes spent, order amount).",
    parameters: { type: "object", properties: { date: DAY } },
  },
  {
    name: "team_sales",
    description:
      "One month of the team's sales: revenue, orders, target and revenue still awaiting " +
      "confirmation; revenue and orders by customer; quantity and revenue by product; orders, " +
      "revenue and target by rep. Lists are sorted by revenue, highest first.",
    parameters: {
      type: "object",
      properties: {
        month: { type: "string", description: "A month, YYYY-MM. Leave it out for this month." },
      },
    },
  },
  {
    name: "pending_approvals",
    description:
      "How many requests from the team wait for the manager's decision right now: leave, new " +
      "customers, display, loyalty and POSM registrations, work plans, and display results " +
      "waiting for their reward.",
  },
];

/** Longest list handed to the model; past this it is told how many there were. */
export const LIST_LIMIT = 25;

/** The tools, run as the caller against their own team. */
export function toolsFor(db: SupabaseClient, today: string): RunTool {
  return async (name, args) => {
    switch (name) {
      case "team_overview": {
        const date = dayArg(args.date, today);
        const data = await read(db.rpc("mgr_dashboard", { p_date: date }));
        return { result: trim(data), source: { tool: name, date } };
      }
      case "team_visits": {
        const date = dayArg(args.date, today);
        const reps = await teamReps(db);
        const data = reps.length === 0
          ? { empty: true }
          : await read(db.rpc("report_activities_of", { p_sps: reps, p_date: date }));
        return { result: trim(data), source: { tool: name, date } };
      }
      case "team_sales": {
        const month = monthArg(args.month, today);
        const reps = await teamReps(db);
        const data = reps.length === 0
          ? { empty: true }
          : await read(db.rpc("report_sales_of", { p_sps: reps, p_month: month }));
        return { result: trim(data), source: { tool: name, month } };
      }
      case "pending_approvals":
        return { result: await read(db.rpc("mgr_approval_counts")), source: { tool: name } };
      default:
        throw new Error(`there is no tool called ${name}`);
    }
  };
}

/** A day the model asked about: today if left out; refused if not a real day or far off. */
export function dayArg(value: unknown, today: string): string {
  if (value === undefined || value === null || value === "") return today;
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value) || !realDay(value)) {
    throw new Error(`date must be a day written YYYY-MM-DD, not ${JSON.stringify(value)}`);
  }
  if (value < "2020-01-01" || value > shift(today, 366)) {
    throw new Error(`there are no figures for ${value}`);
  }
  return value;
}

/** A month the model asked about, as its first day: this month if left out. */
export function monthArg(value: unknown, today: string): string {
  if (value === undefined || value === null || value === "") return `${today.slice(0, 7)}-01`;
  const month = typeof value === "string" ? /^(\d{4}-\d{2})(-\d{2})?$/.exec(value)?.[1] : undefined;
  if (!month) throw new Error(`month must be written YYYY-MM, not ${JSON.stringify(value)}`);
  return dayArg(`${month}-01`, today);
}

/**
 * What the model needs of a report, and no more: ids and picture links are
 * dropped (they cost tokens and mean nothing to it), and a long list keeps its
 * first LIST_LIMIT entries with a count of the rest, so it never takes a cut
 * list for the whole.
 */
export function trim(value: unknown): unknown {
  if (Array.isArray(value)) {
    const kept = value.slice(0, LIST_LIMIT).map(trim);
    return value.length > LIST_LIMIT ? { first: kept, total_count: value.length } : kept;
  }
  if (value !== null && typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value)
        .filter(([key]) => !/(^id$|_id$|_url$)/.test(key))
        .map(([key, v]) => [key, trim(v)]),
    );
  }
  return value;
}

async function teamReps(db: SupabaseClient): Promise<string[]> {
  return ((await read(db.rpc("team_reps", {}))) as string[] | null) ?? [];
}

async function read(
  query: PromiseLike<{ data: unknown; error: { message: string } | null }>,
): Promise<unknown> {
  const { data, error } = await query;
  if (error) throw new Error(error.message);
  return data;
}

function realDay(day: string): boolean {
  // 2026-02-30 parses as 2 March, and 2026-13-01 not at all.
  const d = new Date(`${day}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === day;
}

function shift(day: string, days: number): string {
  const d = new Date(`${day}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}
