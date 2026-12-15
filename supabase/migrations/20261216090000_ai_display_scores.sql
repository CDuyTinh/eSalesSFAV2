-- =============================================================================
-- Chấm trưng bày bằng AI
--
-- At the shelf, after photographing it, a rep may ask a model to score the
-- display against the level's standard: how many facings it counts, whether
-- the level is met, and why. The display-ai-score Edge Function sends the
-- photos and the standard to the model; the answer is a suggestion. The rep's
-- own count and verdict stay the ones that are recorded and paid on, as the
-- legacy kept its AI's answer in columns beside FaceRemark and Evaluate rather
-- than instead of them (see 20260921090000_display_level_standard.sql, which
-- left the Azure branch unported).
--
-- One row per scoring, written by the server and readable by nobody through
-- the API: the rep cannot write their own "the AI agreed". An audit points at
-- the scoring it was made with, and a supervisor deciding the reward sees how
-- often the model disagreed with the rep.
-- =============================================================================

create table ai_display_score (
    id             uuid primary key default gen_random_uuid(),
    salesperson_id uuid not null references salesperson (id),
    visit_id       uuid not null references visit (id) on delete cascade,
    program_id     uuid not null references display_program (id),
    level_id       uuid not null references display_program_level (id),
    asked_at       timestamptz not null default now(),
    photo_count    integer not null check (photo_count between 1 and 6),
    -- The answer, once it is back. ok is null while the model is working,
    -- true with an answer, false when there was none.
    ok             boolean,
    model          text,
    counted_faces  integer check (counted_faces >= 0),
    achieved       boolean,
    confidence     text check (confidence in ('low', 'medium', 'high')),
    summary        text,
    issues         jsonb not null default '[]',
    took_ms        integer
);

create index ai_display_score_by_rep on ai_display_score (salesperson_id, asked_at desc);

alter table ai_display_score enable row level security;
revoke all on table ai_display_score from public, anon, authenticated;

-- The audit made with a scoring, if it was. Set null if the scoring goes, so
-- the audit itself is never lost with it.
alter table display_audit
    add column ai_score_id uuid references ai_display_score (id) on delete set null;

-- -----------------------------------------------------------------------------
-- Takes one of the rep's scorings for today and returns the standard to score
-- against. Only for an open visit of the caller's, and a programme that visit's
-- outlet is audited on at that level, which display_programs_for decides as it
-- does for the audit screen. Each rep has a daily allowance: the model's key is
-- shared, and a scoring is several photographs.
-- -----------------------------------------------------------------------------
create function ai_display_score_take(
    p_visit_id   uuid,
    p_program_id uuid,
    p_level_id   uuid,
    p_photos     integer
)
returns jsonb
language plpgsql
volatile
security definer
set search_path = public, pg_temp
as $$
declare
    -- A day is a day in Vietnam, as everywhere else in the app.
    v_day_start timestamptz := date_trunc('day', now() at time zone 'Asia/Ho_Chi_Minh')
                               at time zone 'Asia/Ho_Chi_Minh';
    v_daily     constant integer := 60;
    v_me        uuid := current_salesperson_id();
    v_customer  uuid;
    v_program   record;
    v_id        uuid;
begin
    if p_photos is null or p_photos not between 1 and 6 then
        raise exception 'chấm bằng AI cần từ 1 đến 6 ảnh';
    end if;

    select customer_id into v_customer
    from visit
    where id = p_visit_id and salesperson_id = v_me and check_out_at is null;
    if v_customer is null then
        raise exception 'lượt ghé này không còn mở';
    end if;

    select * into v_program
    from display_programs_for(v_customer, p_visit_id)
    where program_id = p_program_id and level_id = p_level_id;
    if not found then
        raise exception 'điểm bán này không chấm chương trình đó ở mức đó';
    end if;

    -- Two scorings sent at once must not both slip under the limit.
    perform pg_advisory_xact_lock(hashtext('ai_display_score'), hashtext(v_me::text));
    if (select count(*) from ai_display_score
        where salesperson_id = v_me and asked_at >= v_day_start) >= v_daily then
        raise exception 'đã hết % lần chấm bằng AI hôm nay', v_daily using errcode = 'AID01';
    end if;

    insert into ai_display_score (salesperson_id, visit_id, program_id, level_id, photo_count)
    values (v_me, p_visit_id, p_program_id, p_level_id, p_photos)
    returning id into v_id;

    return jsonb_build_object(
        'id', v_id,
        'program_name', v_program.program_name,
        'specification', v_program.specification,
        'level_name', v_program.level_name,
        'required_faces', v_program.required_faces,
        'required_items', coalesce(v_program.required_items, '[]'::jsonb)
    );
end;
$$;

-- Records the model's answer, or that there was none. Only once, and only by
-- the rep who asked.
create function ai_display_score_done(p_id uuid, p_result jsonb)
returns void
language sql
volatile
security definer
set search_path = public, pg_temp
as $$
    update ai_display_score
       set ok            = coalesce((p_result ->> 'ok')::boolean, false),
           model         = p_result ->> 'model',
           counted_faces = (p_result ->> 'counted_faces')::integer,
           achieved      = (p_result ->> 'achieved')::boolean,
           confidence    = p_result ->> 'confidence',
           summary       = left(p_result ->> 'summary', 600),
           issues        = coalesce(p_result -> 'issues', '[]'::jsonb),
           took_ms       = (p_result ->> 'took_ms')::integer
     where id = p_id and salesperson_id = current_salesperson_id() and ok is null;
$$;

-- Whether a scoring is one the caller made on this visit for this programme,
-- and answered. submit_display_audit runs as the rep, who cannot read the table.
create function ai_display_score_fits(p_id uuid, p_visit_id uuid, p_program_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public, pg_temp
as $$
    select exists (
        select 1 from ai_display_score
        where id = p_id
          and salesperson_id = current_salesperson_id()
          and visit_id = p_visit_id
          and program_id = p_program_id
          and ok
    );
$$;

-- -----------------------------------------------------------------------------
-- submit_display_audit, as in 20260906100000, taking the scoring it was made
-- with when there was one.
-- -----------------------------------------------------------------------------
create or replace function submit_display_audit(p_audit jsonb)
returns uuid
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare
    v_audit_id   uuid := (p_audit ->> 'id')::uuid;
    v_visit_id   uuid := (p_audit ->> 'visit_id')::uuid;
    v_program_id uuid := (p_audit ->> 'program_id')::uuid;
    v_level_id   uuid := (p_audit ->> 'level_id')::uuid;
    v_faces      integer := (p_audit ->> 'counted_faces')::integer;
    v_achieved   boolean := (p_audit ->> 'achieved')::boolean;
    v_ai_score   uuid := nullif(p_audit ->> 'ai_score_id', '')::uuid;
    v_audit_date date := coalesce((p_audit ->> 'audit_date')::date, current_date);
    v_sp_id      uuid := current_salesperson_id();
    v_customer   uuid;
    v_photo_min  integer;
    v_photos     integer;
    v_missing    text;
    v_expected   integer;
    v_scored     integer;
begin
    if v_audit_id is null or v_visit_id is null then
        raise exception 'submit_display_audit needs both id and visit_id';
    end if;

    -- Already booked: a replay from the outbox.
    if exists (select 1 from display_audit where id = v_audit_id) then
        return v_audit_id;
    end if;

    select v.customer_id into v_customer
    from visit v
    where v.id = v_visit_id and v.salesperson_id = v_sp_id;

    if v_customer is null then
        raise exception 'visit % is not an open visit of this salesperson', v_visit_id;
    end if;

    -- A level from another programme would score the display against a target
    -- nobody agreed to, and the pair is what the row's check constraint requires.
    if (v_program_id is null) <> (v_level_id is null) then
        raise exception 'display audit %: program and level must travel together', v_audit_id;
    end if;

    if v_program_id is not null and not exists (
        select 1 from display_program_level
        where id = v_level_id and program_id = v_program_id
    ) then
        raise exception
            'display audit %: level % does not belong to program %',
            v_audit_id, v_level_id, v_program_id;
    end if;

    -- A scoring made elsewhere, by someone else, or never answered would put an
    -- AI's word beside this audit that the AI never gave.
    if v_ai_score is not null
       and not ai_display_score_fits(v_ai_score, v_visit_id, v_program_id) then
        raise exception
            'display audit %: AI scoring % was not made on this visit for this programme',
            v_audit_id, v_ai_score;
    end if;

    select count(*) into v_photos
    from jsonb_array_elements(p_audit -> 'photos');

    -- The step's own configuration decides how many photos are enough. Defaults to
    -- one rather than zero: this step exists to produce a picture, and a market that
    -- has not configured the key still means at least one.
    select coalesce((s.config ->> 'photo_min')::integer, 1) into v_photo_min
    from sales_step s
    where s.form_id = 'display_remark';

    v_photo_min := coalesce(v_photo_min, 1);

    if v_photos < v_photo_min then
        raise exception
            'display audit %: % photos supplied, % required',
            v_audit_id, v_photos, v_photo_min;
    end if;

    -- Storage and the database are separate systems. Checking here is what makes
    -- "the row exists" mean "the photo exists"; the storage select policy limits
    -- this to the rep's own folder, so a path outside it reads as missing.
    select p ->> 'storage_path' into v_missing
    from jsonb_array_elements(p_audit -> 'photos') as p
    where not exists (
        select 1 from storage.objects o
        where o.bucket_id = 'visit-photos'
          and o.name = p ->> 'storage_path'
    )
    limit 1;

    if v_missing is not null then
        raise exception 'display audit %: photo % is not in storage', v_audit_id, v_missing;
    end if;

    -- Rescoring one programme replaces that programme's earlier attempt, photos
    -- included through the cascade, and leaves the others alone.
    delete from display_audit
    where visit_id = v_visit_id
      and program_id is not distinct from v_program_id;

    insert into display_audit (
        id, visit_id, customer_id, salesperson_id, audit_date, note,
        photo_count, client_created_at,
        program_id, level_id, counted_faces, achieved, ai_score_id
    )
    values (
        v_audit_id, v_visit_id, v_customer, v_sp_id, v_audit_date,
        nullif(p_audit ->> 'note', ''),
        v_photos,
        coalesce((p_audit ->> 'client_created_at')::timestamptz, now()),
        v_program_id, v_level_id, v_faces, v_achieved, v_ai_score
    );

    insert into display_audit_photo (
        display_audit_id, storage_path, taken_at, lat, lng, file_size
    )
    select
        v_audit_id,
        p ->> 'storage_path',
        coalesce((p ->> 'taken_at')::timestamptz, now()),
        (p ->> 'lat')::double precision,
        (p ->> 'lng')::double precision,
        (p ->> 'file_size')::integer
    from jsonb_array_elements(p_audit -> 'photos') as p;

    -- How many programmes this outlet owes, and how many now have a row.
    select count(*) into v_expected
    from display_programs_for(v_customer, v_visit_id);

    select count(*) into v_scored
    from display_audit
    where visit_id = v_visit_id and program_id is not null;

    -- Done when every programme is scored. With no programmes the plain audit
    -- just written is the whole of the step, which is what it was before.
    if v_expected = 0 or v_scored >= v_expected then
        insert into visit_step_result (visit_id, form_id, completed_at, payload)
        values (
            v_visit_id,
            'display_remark',
            now(),
            jsonb_build_object(
                'display_audit_id', v_audit_id,
                'photo_count', v_photos,
                'programs_scored', v_scored,
                'programs_expected', v_expected
            )
        )
        on conflict (visit_id, form_id) do update
            set completed_at = excluded.completed_at,
                payload      = excluded.payload;
    end if;

    return v_audit_id;
end;
$$;

-- -----------------------------------------------------------------------------
-- mgr_display_results, as in 20261126090000, with how often the model scored
-- the audits behind a result and how often it disagreed with the rep, so the
-- supervisor deciding the reward knows which verdicts to look at twice.
-- -----------------------------------------------------------------------------
create or replace function mgr_display_results(p_decided boolean default false)
returns jsonb
language sql
stable
security definer
set search_path = public, pg_temp
as $$
    select coalesce(jsonb_agg(row order by (row ->> 'program_code'), (row ->> 'customer_code')), '[]'::jsonb)
    from (
        select jsonb_build_object(
            'registration_id', g.id,
            'program_code', p.code,
            'program_name', p.name,
            'program_to', p.to_date,
            'level_name', l.name,
            'reward_type', l.reward_type,
            'reward_amount', l.bonus_amount * greatest(g.portion, 1),
            'reward_percent', l.reward_percent,
            'reward_qty', l.reward_qty * greatest(g.portion, 1),
            'reward_product', pr.name,
            'customer_code', c.code,
            'customer_name', c.name,
            'salesperson', staff_brief(trade_registration_rep(g.salesperson_id, g.customer_id)),
            'audits', a.audits,
            'achieved', a.achieved,
            'last_audit', a.last_audit,
            'decision', case when r.id is null then null else r.status end,
            'decision_note', r.decision_note,
            'ai_checked', ai.checked,
            'ai_disagreed', ai.disagreed,
            'ai_last_summary', ai.last_summary
        ) as row
        from display_registration g
        join display_program p on p.id = g.program_id
        join display_program_level l on l.id = g.level_id
        join customer c on c.id = g.customer_id
        left join product pr on pr.id = l.reward_product_id
        left join display_reward r on r.registration_id = g.id
        left join lateral (
            select count(*) as audits,
                   count(*) filter (where da.achieved) as achieved,
                   max(da.audit_date) as last_audit
            from display_audit da
            where da.program_id = g.program_id and da.customer_id = g.customer_id
        ) a on true
        left join lateral (
            select count(*) as checked,
                   count(*) filter (where s.achieved is distinct from da.achieved) as disagreed,
                   (array_agg(s.summary order by da.audit_date desc, s.asked_at desc))[1] as last_summary
            from display_audit da
            join ai_display_score s on s.id = da.ai_score_id and s.ok
            where da.program_id = g.program_id and da.customer_id = g.customer_id
        ) ai on true
        where g.status = 'approved'
          and trade_registration_rep(g.salesperson_id, g.customer_id) in (select team_salesperson_ids())
          and (r.id is not null) = p_decided
    ) rows;
$$;

revoke execute on function ai_display_score_take(uuid, uuid, uuid, integer) from public, anon;
revoke execute on function ai_display_score_done(uuid, jsonb) from public, anon;
revoke execute on function ai_display_score_fits(uuid, uuid, uuid) from public, anon;
grant execute on function ai_display_score_take(uuid, uuid, uuid, integer) to authenticated;
grant execute on function ai_display_score_done(uuid, jsonb) to authenticated;
grant execute on function ai_display_score_fits(uuid, uuid, uuid) to authenticated;
