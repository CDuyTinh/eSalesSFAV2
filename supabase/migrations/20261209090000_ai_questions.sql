-- =============================================================================
-- Hỏi nhanh: a manager asks a question about their team in plain words, and
-- the mgr-ask Edge Function has a model answer it from the team's figures.
--
-- One row per question asked. The model's key is shared by every manager, so
-- each may ask a fixed number of questions a day; the rows are also the record
-- of who asked what, and of which figures each answer was drawn from. Nothing
-- reads or writes the table but the two functions below: no policy, no grant.
-- =============================================================================

create table ai_question (
    id             uuid primary key default gen_random_uuid(),
    salesperson_id uuid not null references salesperson (id),
    asked_at       timestamptz not null default now(),
    question       text not null check (char_length(question) between 1 and 300),
    -- Filled in once the answer is out: the tools the model called, whether an
    -- answer came back, and how long it took.
    tools          text[],
    answered       boolean,
    took_ms        integer
);

create index ai_question_by_asker on ai_question (salesperson_id, asked_at desc);

alter table ai_question enable row level security;
revoke all on table ai_question from public, anon, authenticated;

-- Takes one of the caller's questions for today and records it; returns its id.
-- Refused to reps (the answers are about a team), and once today's are used up.
create function ai_question_take(p_question text)
returns uuid
language plpgsql
volatile
security definer
set search_path = public, pg_temp
as $$
declare
    -- A day is a day in Vietnam, as everywhere else in the app.
    v_day_start timestamptz := date_trunc('day', now() at time zone 'Asia/Ho_Chi_Minh')
                               at time zone 'Asia/Ho_Chi_Minh';
    v_daily     constant integer := 30;
    v_me        uuid := current_salesperson_id();
    v_id        uuid;
begin
    if not exists (select 1 from salesperson
                   where id = v_me and is_active and position <> 'sr') then
        raise exception 'hỏi nhanh chỉ dành cho quản lý';
    end if;

    -- Two questions sent at once must not both slip under the limit.
    perform pg_advisory_xact_lock(hashtext('ai_question'), hashtext(v_me::text));
    if (select count(*) from ai_question
        where salesperson_id = v_me and asked_at >= v_day_start) >= v_daily then
        raise exception 'đã hết % câu hỏi hôm nay', v_daily using errcode = 'AIQ01';
    end if;

    insert into ai_question (salesperson_id, question)
    values (v_me, btrim(p_question))
    returning id into v_id;
    return v_id;
end;
$$;

-- Records how a question went. Only the one who asked it can.
create function ai_question_done(p_id uuid, p_tools text[], p_answered boolean, p_took_ms integer)
returns void
language sql
volatile
security definer
set search_path = public, pg_temp
as $$
    update ai_question
       set tools = p_tools, answered = p_answered, took_ms = p_took_ms
     where id = p_id and salesperson_id = current_salesperson_id();
$$;

revoke execute on function ai_question_take(text) from public, anon;
revoke execute on function ai_question_done(uuid, text[], boolean, integer) from public, anon;
grant execute on function ai_question_take(text) to authenticated;
grant execute on function ai_question_done(uuid, text[], boolean, integer) to authenticated;
