-- A fix the phone marked as mocked: kept with the clock-in and the check-in it
-- came with, false unless said, and shown to the rep's supervisor on the map.

do $$
declare
    v_rep    uuid := pg_temp.sp('nvbh01');
    -- Long before any seeded data, so nothing else lives on this day.
    v_day    date := date '2025-02-04';
    v_shop1  uuid;
    v_shop2  uuid;
    v_rep_day jsonb;
begin
    perform pg_temp.act_as_admin();
    select c.id into v_shop1 from customer c
      join salesperson s on s.id = v_rep and s.branch_id = c.branch_id
     order by c.code limit 1;
    select c.id into v_shop2 from customer c
      join salesperson s on s.id = v_rep and s.branch_id = c.branch_id
     where c.id <> v_shop1 order by c.code limit 1;

    insert into timekeeping (salesperson_id, branch_id, type, work_date, happened_at, mock_location)
    select v_rep, branch_id, 'check_in', v_day, (v_day + time '08:00') at time zone 'Asia/Ho_Chi_Minh', true
      from salesperson where id = v_rep;

    -- One check-in from a mocked fix, and one sent the way the app sent it
    -- before: without the field.
    insert into visit (customer_id, salesperson_id, branch_id, visit_date, status, check_in_at,
                       check_in_lat, check_in_lng, check_in_mock)
    select v_shop1, v_rep, branch_id, v_day, 'completed', (v_day + time '09:00') at time zone 'Asia/Ho_Chi_Minh',
           10.77, 106.70, true
      from salesperson where id = v_rep;
    insert into visit (customer_id, salesperson_id, branch_id, visit_date, status, check_in_at,
                       check_in_lat, check_in_lng)
    select v_shop2, v_rep, branch_id, v_day, 'completed', (v_day + time '10:00') at time zone 'Asia/Ho_Chi_Minh',
           10.78, 106.71
      from salesperson where id = v_rep;

    perform pg_temp.check(
        (select not check_in_mock from visit where salesperson_id = v_rep and customer_id = v_shop2 and visit_date = v_day),
        'a check-in sent without the field is not flagged');

    perform pg_temp.act_as('gsbh01');
    v_rep_day := mgr_location_map(v_day, v_rep) -> 0;
    perform pg_temp.check((v_rep_day ->> 'clock_in_mock')::boolean,
        'the supervisor sees the clock-in flagged');
    perform pg_temp.check((v_rep_day -> 'visits' -> 0 ->> 'mock')::boolean,
        'the supervisor sees the mocked check-in flagged');
    perform pg_temp.check(not (v_rep_day -> 'visits' -> 1 ->> 'mock')::boolean,
        'and the other one not');
end;
$$;

do $$ begin raise exception 'ALL PASSED'; end $$;
