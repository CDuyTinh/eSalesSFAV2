-- A day left open at midnight: the nightly job abandons the day's open visit,
-- clocks the rep out at the day's last recorded activity, and touches nothing
-- that is still running or was closed by hand.

do $$
declare
    v_rep    uuid := pg_temp.sp('nvbh01');
    v_other  uuid := pg_temp.sp('nvbh02');
    v_closed uuid := pg_temp.sp('nvbh03');
    -- Long before any seeded data, so nothing else lives on these days.
    v_day    date := date '2025-02-03';
    v_today  date := (now() at time zone 'Asia/Ho_Chi_Minh')::date;
    v_shop1  uuid;
    v_shop2  uuid;
    v_open   uuid := gen_random_uuid();
    v        jsonb;
    v_out    timekeeping%rowtype;
begin
    select c.id into v_shop1 from customer c
      join salesperson s on s.id = v_rep and s.branch_id = c.branch_id
     order by c.code limit 1;
    select c.id into v_shop2 from customer c
      join salesperson s on s.id = v_rep and s.branch_id = c.branch_id
     where c.id <> v_shop1 order by c.code limit 1;

    -- nvbh01 on v_day: clocked in 08:00, one visit done 09:00-10:30, one checked
    -- into at 11:00 and never left, a trace point at 11:20 — and one at 01:00 the
    -- next morning, which belongs to another date and must not stretch the day.
    insert into timekeeping (salesperson_id, branch_id, type, work_date, happened_at)
    select v_rep, branch_id, 'check_in', v_day, (v_day + time '08:00') at time zone 'Asia/Ho_Chi_Minh'
      from salesperson where id = v_rep;
    insert into visit (customer_id, salesperson_id, branch_id, visit_date, status, check_in_at, check_out_at)
    select v_shop1, v_rep, branch_id, v_day, 'completed',
           (v_day + time '09:00') at time zone 'Asia/Ho_Chi_Minh',
           (v_day + time '10:30') at time zone 'Asia/Ho_Chi_Minh'
      from salesperson where id = v_rep;
    insert into visit (id, customer_id, salesperson_id, branch_id, visit_date, status, check_in_at)
    select v_open, v_shop2, v_rep, branch_id, v_day, 'in_progress',
           (v_day + time '11:00') at time zone 'Asia/Ho_Chi_Minh'
      from salesperson where id = v_rep;
    insert into location_trace (salesperson_id, recorded_at, lat, lng) values
        (v_rep, (v_day + time '11:20') at time zone 'Asia/Ho_Chi_Minh', 10.8, 106.7),
        (v_rep, (v_day + 1 + time '01:00') at time zone 'Asia/Ho_Chi_Minh', 10.8, 106.7);

    -- nvbh02 clocked in on v_day and did nothing else; and is clocked in today.
    insert into timekeeping (salesperson_id, branch_id, type, work_date, happened_at)
    select v_other, branch_id, 'check_in', v_day, (v_day + time '07:45') at time zone 'Asia/Ho_Chi_Minh'
      from salesperson where id = v_other;
    insert into timekeeping (salesperson_id, branch_id, type, work_date, happened_at)
    select v_other, branch_id, 'check_in', v_today, now()
      from salesperson where id = v_other
    on conflict do nothing;

    -- nvbh03 closed v_day by hand.
    insert into timekeeping (salesperson_id, branch_id, type, work_date, happened_at)
    select v_closed, branch_id, t, v_day, (v_day + h) at time zone 'Asia/Ho_Chi_Minh'
      from salesperson, (values ('check_in'::timekeeping_type, time '08:00'),
                                ('check_out'::timekeeping_type, time '17:00')) p(t, h)
     where id = v_closed;

    -- A rep cannot run it: it writes for everyone.
    perform pg_temp.act_as('nvbh01');
    perform pg_temp.check_refused('select close_stale_work_days()', 'permission denied',
        'the nightly job is not callable through the API');

    perform pg_temp.act_as_admin();
    v := close_stale_work_days();
    perform pg_temp.check((v ->> 'days_closed')::int >= 2 and (v ->> 'visits_abandoned')::int >= 1,
        'the job reports what it closed');

    select * into v_out from timekeeping
     where salesperson_id = v_rep and work_date = v_day and type = 'check_out';
    perform pg_temp.check(v_out.auto_closed, 'the open day gets a clock-out marked as automatic');
    perform pg_temp.check(v_out.happened_at = (v_day + time '11:20') at time zone 'Asia/Ho_Chi_Minh',
        'clocked out at the last activity of that date, not the next morning''s point');

    perform pg_temp.check(
        (select status = 'abandoned' and check_out_at is null from visit where id = v_open),
        'the visit left open is abandoned, with no check-out time made up');

    perform pg_temp.check(
        (select happened_at = (v_day + time '07:45') at time zone 'Asia/Ho_Chi_Minh'
           from timekeeping where salesperson_id = v_other and work_date = v_day and type = 'check_out'),
        'a day with nothing after the clock-in closes at the clock-in');

    perform pg_temp.check(
        not exists (select 1 from timekeeping
                     where salesperson_id = v_other and work_date = v_today and type = 'check_out'),
        'today is left running');

    perform pg_temp.check(
        (select count(*) = 1 and bool_and(not auto_closed) from timekeeping
          where salesperson_id = v_closed and work_date = v_day and type = 'check_out'),
        'a day closed by hand keeps its own clock-out');

    v := close_stale_work_days();
    perform pg_temp.check((v ->> 'days_closed')::int = 0 and (v ->> 'visits_abandoned')::int = 0,
        'a second run finds nothing left to close');

    perform pg_temp.check(
        (select count(*) = 1 from cron.job
          where jobname = 'close-stale-work-days' and schedule = '15 17 * * *'),
        'scheduled nightly, 00:15 in Vietnam');
end;
$$;

do $$ begin raise exception 'ALL PASSED'; end $$;
