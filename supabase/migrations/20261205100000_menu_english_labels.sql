-- English labels for the two menu entries that were added with a Vietnamese one
-- only, so an app set to English showed them in Vietnamese. The words are the
-- ones the screens they open already use for their titles.
insert into translation (lang_code, key, value) values
    ('en', 'menu_trade_promotion', 'Promotions'),
    ('en', 'menu_stock_out_date',  'Near-expiry goods')
on conflict (lang_code, key) do update set value = excluded.value;
