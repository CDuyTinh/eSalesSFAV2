-- Every text the server hands the app in Vietnamese also exists in English, so
-- that switching the app to English cannot leave a label in Vietnamese. A new
-- menu entry or step that brings only its Vietnamese title fails here.

do $$
declare
    v_missing text;
begin
    select string_agg(v.key, ', ' order by v.key) into v_missing
      from translation v
     where v.lang_code = 'vi'
       and not exists (select 1 from translation e where e.lang_code = 'en' and e.key = v.key);

    perform pg_temp.check(v_missing is null, 'no English text for: ' || coalesce(v_missing, ''));
end;
$$;

do $$ begin raise exception 'ALL PASSED'; end $$;
