-- =============================================================================
-- Fixes from a mock location app, flagged.
--
-- Android marks a location that came from a mock location app (Location.isMock;
-- isFromMockProvider before Android 12), the usual way to clock in or check in
-- from somewhere else. The rep's app now sends that mark with the fix it took
-- for a clock-in and a check-in, and it is kept here with them.
--
-- A flag, not a refusal: a phone can be wrong, a developer setting can be left
-- on, and the supervisor who knows the rep decides. Nor is it proof the other
-- way: a rooted phone can hide the mark, which is what Play Integrity is for.
--
-- The staff map (mgr_location_map) carries the flags to the supervisor: each
-- visit's, and whether the day's clock-in was flagged.
-- =============================================================================

alter table public.visit
    add column if not exists check_in_mock boolean not null default false;
comment on column public.visit.check_in_mock is
    'The check-in fix came from a mock location app, as the phone reported it (Location.isMock).';

alter table public.timekeeping
    add column if not exists mock_location boolean not null default false;
comment on column public.timekeeping.mock_location is
    'The punch''s fix came from a mock location app, as the phone reported it (Location.isMock).';

-- As in 20261116093000_location_map_supervisors.sql, with the two flags added.
create or replace function mgr_location_map(p_date date, p_rep uuid default null)
returns jsonb
language plpgsql
stable
security definer
set search_path = public, pg_temp
as $$
begin
    if p_rep is not null and not is_team_member(p_rep) then
        raise exception 'nhân viên không thuộc nhóm của bạn';
    end if;
    return coalesce((
        select jsonb_agg(jsonb_build_object(
            'rep', jsonb_build_object('id', s.id, 'code', s.code, 'name', s.full_name),
            'position', s.position,
            'clock_in', (select min(t.happened_at) from timekeeping t
                         where t.salesperson_id = s.id and t.work_date = p_date and t.type = 'check_in'),
            'clock_in_mock', coalesce((select bool_or(t.mock_location) from timekeeping t
                         where t.salesperson_id = s.id and t.work_date = p_date and t.type = 'check_in'), false),
            'clock_out', (select max(t.happened_at) from timekeeping t
                          where t.salesperson_id = s.id and t.work_date = p_date and t.type = 'check_out'),
            'path', coalesce((
                select jsonb_agg(jsonb_build_array(l.lat, l.lng, l.recorded_at) order by l.recorded_at)
                from location_trace l
                where l.salesperson_id = s.id
                  and (l.recorded_at at time zone 'Asia/Ho_Chi_Minh')::date = p_date
            ), '[]'::jsonb),
            'visits', coalesce((
                select jsonb_agg(jsonb_build_object(
                    'customer_code', c.code, 'customer_name', c.name,
                    'lat', coalesce(v.check_in_lat, c.lat), 'lng', coalesce(v.check_in_lng, c.lng),
                    'check_in_at', v.check_in_at, 'check_out_at', v.check_out_at, 'status', v.status,
                    'distance_m', v.check_in_distance_m,
                    'mock', v.check_in_mock
                ) order by v.check_in_at)
                from visit v join customer c on c.id = v.customer_id
                where v.salesperson_id = s.id and v.visit_date = p_date and v.check_in_at is not null
            ), '[]'::jsonb)
        ) order by s.position desc, s.code)
        from salesperson s
        where (s.id in (select team_reps())
               or (s.id in (select team_salesperson_ids()) and s.position <> 'sr'))
          and (p_rep is null or s.id = p_rep)
    ), '[]'::jsonb);
end;
$$;
