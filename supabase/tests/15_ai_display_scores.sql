-- Chấm trưng bày bằng AI: a rep takes a scoring on an open visit of theirs for a
-- programme the outlet is audited on, the answer is recorded by the server, an
-- audit may carry it and nothing else, a supervisor sees how often the model
-- disagreed, and each rep has a daily allowance.

do $$
declare
    v_rep     uuid := pg_temp.sp('nvbh01');
    v_branch  uuid;
    v_reg     display_registration;
    v_level   display_program_level;
    v_visit   uuid;
    v_taken   jsonb;
    v_score   uuid;
    v_audit   uuid := gen_random_uuid();
    v_path    text;
    v_seen    integer;
    v_row     jsonb;
begin
    perform pg_temp.act_as_admin();
    select branch_id into v_branch from salesperson where id = v_rep;

    -- An approved signup to a programme in the rep's branch. The seed's may have
    -- ended; this test is about the scoring, not the calendar, so the programme
    -- runs today (rolled back with the rest).
    select g.* into v_reg
    from display_registration g
    join display_program p on p.id = g.program_id
    where g.status = 'approved' and p.is_active and p.requires_registration
      and (p.branch_id is null or p.branch_id = v_branch)
    order by p.to_date desc, g.created_at
    limit 1;
    perform pg_temp.check(v_reg.id is not null, 'the seed has an approved display signup');
    update display_program
       set from_date = least(from_date, current_date), to_date = greatest(to_date, current_date)
     where id = v_reg.program_id;
    select * into v_level from display_program_level where id = v_reg.level_id;

    -- Whatever the rep really scored today stays out of the count.
    update ai_display_score set asked_at = now() - interval '2 days' where salesperson_id = v_rep;

    insert into visit (customer_id, salesperson_id, branch_id, visit_date, status, check_in_at)
    values (v_reg.customer_id, v_rep, v_branch, current_date, 'in_progress', now())
    returning id into v_visit;

    -- The rep takes a scoring and is handed the standard to score against.
    perform pg_temp.act_as('nvbh01');
    v_taken := ai_display_score_take(v_visit, v_reg.program_id, v_reg.level_id, 2);
    v_score := (v_taken ->> 'id')::uuid;
    perform pg_temp.check(v_score is not null, 'a rep may ask for a scoring on their open visit');
    perform pg_temp.check(
        (v_taken ->> 'required_faces')::integer = v_level.required_faces
        and v_taken ->> 'level_name' = v_level.name
        and jsonb_typeof(v_taken -> 'required_items') = 'array',
        'the scoring comes with the level''s standard');

    perform pg_temp.check_refused(
        format('select ai_display_score_take(%L, %L, %L, 0)', v_visit, v_reg.program_id, v_reg.level_id),
        'từ 1 đến 6 ảnh', 'a scoring needs a photo');
    perform pg_temp.check_refused(
        format('select ai_display_score_take(%L, %L, %L, 2)', v_visit, v_reg.program_id, gen_random_uuid()),
        'không chấm chương trình đó', 'only at the level the outlet is audited on');

    -- Someone else cannot score on this rep's visit, nor write its answer.
    perform pg_temp.act_as('nvbh02');
    perform pg_temp.check_refused(
        format('select ai_display_score_take(%L, %L, %L, 2)', v_visit, v_reg.program_id, v_reg.level_id),
        'không còn mở', 'another rep may not score on this visit');
    perform ai_display_score_done(v_score, '{"ok": true, "counted_faces": 99, "achieved": true}');

    -- The asker records the answer: the model counted short and said no.
    perform pg_temp.act_as('nvbh01');
    perform ai_display_score_done(v_score, jsonb_build_object(
        'ok', true, 'model', 'test-model', 'took_ms', 1800,
        'counted_faces', v_level.required_faces - 1, 'achieved', false,
        'confidence', 'medium', 'summary', 'Thiếu một mặt so với mức đăng ký.',
        'issues', jsonb_build_array('Thiếu 1 mặt')));
    -- Once only.
    perform ai_display_score_done(v_score, '{"ok": false}');

    perform pg_temp.check_refused($q$ select count(*) from ai_display_score $q$,
        'permission denied', 'the scorings are not readable through the API');

    perform pg_temp.act_as_admin();
    perform pg_temp.check(
        (select ok and counted_faces = v_level.required_faces - 1 and not achieved
                and confidence = 'medium' and model = 'test-model' and took_ms = 1800
                and issues = '["Thiếu 1 mặt"]'::jsonb
           from ai_display_score where id = v_score),
        'the answer is kept as its asker recorded it, once');

    -- The rep disagrees and submits their own count, with the scoring beside it.
    v_path := v_rep || '/' || v_visit || '/ai-test.jpg';
    insert into storage.objects (bucket_id, name) values ('visit-photos', v_path);
    perform pg_temp.act_as('nvbh01');
    perform pg_temp.check_refused(
        format('select submit_display_audit(%L::jsonb)', jsonb_build_object(
            'id', gen_random_uuid(), 'visit_id', v_visit,
            'program_id', v_reg.program_id, 'level_id', v_reg.level_id,
            'counted_faces', v_level.required_faces, 'achieved', true,
            'photos', jsonb_build_array(jsonb_build_object('storage_path', v_path)),
            'ai_score_id', gen_random_uuid())),
        'was not made on this visit', 'an audit cannot claim a scoring that was not made');
    perform submit_display_audit(jsonb_build_object(
        'id', v_audit, 'visit_id', v_visit,
        'program_id', v_reg.program_id, 'level_id', v_reg.level_id,
        'counted_faces', v_level.required_faces, 'achieved', true,
        'photos', jsonb_build_array(jsonb_build_object('storage_path', v_path)),
        'ai_score_id', v_score));

    perform pg_temp.act_as_admin();
    perform pg_temp.check(
        (select ai_score_id = v_score and counted_faces = v_level.required_faces and achieved
           from display_audit where id = v_audit),
        'the audit keeps the rep''s own count and verdict, with the scoring beside them');

    -- The supervisor sees that the model disagreed.
    perform pg_temp.act_as('amkv01');
    select x into v_row
    from jsonb_array_elements(mgr_display_results(false) || mgr_display_results(true)) x
    where x ->> 'registration_id' = v_reg.id::text;
    perform pg_temp.check(
        (v_row ->> 'ai_checked')::integer >= 1 and (v_row ->> 'ai_disagreed')::integer >= 1
        and v_row ->> 'ai_last_summary' = 'Thiếu một mặt so với mức đăng ký.',
        'the result says the model scored it and disagreed');

    -- Use up the rest of today's allowance.
    perform pg_temp.act_as_admin();
    insert into ai_display_score (salesperson_id, visit_id, program_id, level_id, photo_count)
    select v_rep, v_visit, v_reg.program_id, v_reg.level_id, 1 from generate_series(1, 59);
    select count(*) into v_seen from ai_display_score
     where salesperson_id = v_rep
       and asked_at >= date_trunc('day', now() at time zone 'Asia/Ho_Chi_Minh') at time zone 'Asia/Ho_Chi_Minh';
    perform pg_temp.check(v_seen >= 60, 'sixty scorings asked today');
    perform pg_temp.act_as('nvbh01');
    perform pg_temp.check_refused(
        format('select ai_display_score_take(%L, %L, %L, 1)', v_visit, v_reg.program_id, v_reg.level_id),
        'đã hết 60 lần', 'the sixty-first scoring today is refused');

    -- A closed visit cannot be scored any more.
    perform pg_temp.act_as_admin();
    update ai_display_score set asked_at = now() - interval '1 day 1 hour' where salesperson_id = v_rep;
    update visit set check_out_at = now(), status = 'completed' where id = v_visit;
    perform pg_temp.act_as('nvbh01');
    perform pg_temp.check_refused(
        format('select ai_display_score_take(%L, %L, %L, 1)', v_visit, v_reg.program_id, v_reg.level_id),
        'không còn mở', 'a closed visit is not scored');
end;
$$;

do $$ begin raise exception 'ALL PASSED'; end $$;
