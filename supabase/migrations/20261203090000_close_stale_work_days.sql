-- =============================================================================
-- A working day still open at midnight is closed overnight by the database.
--
-- The day is keyed by work_date, and every client asks about today: past
-- midnight the app offers "start the day" for the new date, and nothing could
-- clock the rep out of the old one any more. Seen on a device on 09/11: clocked
-- in 22:37, a visit checked out at 00:01, and 09/11 left open for good — no
-- clock-out on the activity report, no end to the working time.
--
-- The legacy backend had the same gap and a job for it (InsertCO). This is that
-- job, run by pg_cron shortly after midnight in Vietnam, for every rep and every
-- supervisor (managers clock in through the same table):
--
--   * Visits still in progress from an earlier day become `abandoned`, exactly
--     as close_abandoned_visits does when the rep next opens the route — but for
--     everyone, including a rep who does not open the app the next day. Their
--     check_out_at stays null, for the reason given there: a time made up after
--     the fact would feed working-time reporting.
--
--   * A day with a clock-in and no clock-out gets a clock-out at the last thing
--     the rep is known to have done that day: a visit's check-in or check-out, an
--     order, a point of the location trace — or the clock-in itself, if nothing
--     followed it. That is the latest moment the rep was demonstrably working,
--     never later. The punch is marked `auto_closed`, so a report can tell it
--     from one the rep made.
--
-- "Today" is the Vietnamese date read on the server, not a client's: nobody's
-- clock can ask for a day that is still running to be closed.
-- =============================================================================

alter table timekeeping
    add column auto_closed boolean not null default false;

comment on column timekeeping.auto_closed is
    'True for a clock-out written by close_stale_work_days because the day was '
    'still open after midnight; its happened_at is the last recorded activity of '
    'that day. False for every punch a person made.';

create function close_stale_work_days()
returns jsonb
language plpgsql
-- Definer: it runs from pg_cron with no user behind it, and it writes for every
-- salesperson. It is not granted to any API role (see below).
security definer
set search_path = public, pg_temp
as $$
declare
    v_today  date := (now() at time zone 'Asia/Ho_Chi_Minh')::date;
    v_visits integer;
    v_days   integer;
begin
    update visit
       set status     = 'abandoned',
           updated_at = now()
     where status     = 'in_progress'
       and visit_date < v_today;
    get diagnostics v_visits = row_count;

    insert into timekeeping (salesperson_id, branch_id, type, work_date, happened_at, auto_closed)
    select ci.salesperson_id,
           ci.branch_id,
           'check_out',
           ci.work_date,
           greatest(
               ci.happened_at,
               (select max(greatest(v.check_in_at, coalesce(v.check_out_at, v.check_in_at)))
                  from visit v
                 where v.salesperson_id = ci.salesperson_id
                   and v.visit_date = ci.work_date),
               (select max(o.client_created_at)
                  from sales_order o
                 where o.salesperson_id = ci.salesperson_id
                   and o.order_date = ci.work_date),
               -- The trace only ever holds points inside the open day
               -- (submit_locations), so its last one that date is the day's end.
               (select max(t.recorded_at)
                  from location_trace t
                 where t.salesperson_id = ci.salesperson_id
                   and t.recorded_at >= ci.happened_at
                   and (t.recorded_at at time zone 'Asia/Ho_Chi_Minh')::date = ci.work_date)
           ),
           true
      from timekeeping ci
     where ci.type = 'check_in'
       and ci.work_date < v_today
       and not exists (
           select 1 from timekeeping co
            where co.salesperson_id = ci.salesperson_id
              and co.work_date = ci.work_date
              and co.type = 'check_out'
       )
    -- A clock-out made by the rep while this ran wins; nothing is overwritten.
    on conflict (salesperson_id, work_date, type) do nothing;
    get diagnostics v_days = row_count;

    return jsonb_build_object('visits_abandoned', v_visits, 'days_closed', v_days);
end;
$$;

comment on function close_stale_work_days() is
    'Nightly (pg_cron): abandons visits left in progress on an earlier day and clocks '
    'out days left open, at the day''s last recorded activity. Returns the counts.';

-- Internal: only pg_cron (as the owner) calls it. Supabase grants new functions
-- to anon and authenticated directly, so revoking from public alone is not enough.
revoke execute on function close_stale_work_days() from public, anon, authenticated;

-- 00:15 in Vietnam, after apply-due-route-assignments at 00:05.
select cron.schedule('close-stale-work-days', '15 17 * * *', 'select public.close_stale_work_days()');
