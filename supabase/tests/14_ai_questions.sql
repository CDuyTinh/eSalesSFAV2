-- Hỏi nhanh: a manager's questions are recorded and counted against a daily
-- allowance; a rep may not ask, and nobody reads the record through the API.

do $$
declare
    v_boss  uuid := pg_temp.sp('gsbh01');
    v_id    uuid;
    v_seen  integer;
begin
    -- Whatever the demo supervisor really asked today stays out of the count.
    update ai_question set asked_at = now() - interval '2 days' where salesperson_id = v_boss;

    perform pg_temp.act_as('gsbh01');
    v_id := ai_question_take('  Doanh số nhóm hôm nay?  ');
    perform pg_temp.check(v_id is not null, 'a supervisor may ask');

    perform ai_question_done(v_id, array['team_overview'], true, 2400);

    perform pg_temp.act_as('nvbh01');
    perform pg_temp.check_refused($q$ select ai_question_take('Doanh số của tôi?') $q$,
        'chỉ dành cho quản lý', 'a rep may not ask');
    -- Someone else's question cannot be rewritten.
    perform ai_question_done(v_id, array['forged'], false, 1);

    perform pg_temp.check_refused($q$ select count(*) from ai_question $q$,
        'permission denied', 'the record is not readable through the API');

    perform pg_temp.act_as_admin();
    perform pg_temp.check(
        (select question = 'Doanh số nhóm hôm nay?' and tools = array['team_overview']
                and answered and took_ms = 2400 and salesperson_id = v_boss
           from ai_question where id = v_id),
        'the question is kept trimmed, with how it went, and only its asker could say how');

    -- Use up the rest of today's allowance.
    insert into ai_question (salesperson_id, question)
    select v_boss, 'q' || g from generate_series(1, 29) g;
    select count(*) into v_seen from ai_question
     where salesperson_id = v_boss
       and asked_at >= date_trunc('day', now() at time zone 'Asia/Ho_Chi_Minh') at time zone 'Asia/Ho_Chi_Minh';
    perform pg_temp.check(v_seen >= 30, 'thirty questions asked today');

    perform pg_temp.act_as('gsbh01');
    perform pg_temp.check_refused($q$ select ai_question_take('Thêm một câu?') $q$,
        'đã hết 30 câu hỏi hôm nay', 'the thirty-first question today is refused');

    -- Yesterday's questions do not count.
    perform pg_temp.act_as_admin();
    update ai_question set asked_at = now() - interval '1 day 1 hour' where salesperson_id = v_boss;
    perform pg_temp.act_as('gsbh01');
    perform pg_temp.check(ai_question_take('Lại từ đầu?') is not null, 'a new day, a new allowance');
end;
$$;

do $$ begin raise exception 'ALL PASSED'; end $$;
