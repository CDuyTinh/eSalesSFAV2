-- =============================================================================
-- Demo data: keep the seeded programmes and targets running through 2027.
--
-- The seed gave promotions, trade programmes and targets windows of a few
-- months around August–November 2026. By December most had ended, and the demo
-- lost what it exists to show: no promotion on an NGK001 order, no display to
-- audit, no loyalty programme, no focus products, no market survey, and an
-- Overview with no target for the month.
--
-- Only demo rows change, picked by their seeded codes and dates, and only end
-- dates move (a start date never does), so history recorded inside the old
-- windows — orders, audits, registrations, rewards — stays inside them.
-- The SQL tests no longer depend on these dates: each one sets the window it
-- needs inside its own rolled-back transaction.
-- =============================================================================

-- Promotions: the rules, their budget and the manual promotions.
update discount_sequence
   set to_date = date '2027-12-31'
 where is_active
   and to_date < date '2027-12-31';

update discount_budget
   set to_date = date '2027-12-31'
 where to_date < date '2027-12-31';

update manual_promotion
   set to_date = date '2027-12-31'
 where to_date < date '2027-12-31';

-- Display programmes, staggered as seeded so the demo shows both phases:
-- TBQ0926 is audited until the end of November 2027 and pays its rewards in the
-- month after (its reward window being its end date plus a month); TB2609's
-- audits are over and its rewards stay payable on orders through 2027.
update display_program
   set to_date     = date '2027-11-30',
       reward_from = date '2027-11-30',
       reward_to   = date '2027-12-30'
 where code = 'TBQ0926';

update display_program
   set reward_to = date '2027-12-31'
 where code = 'TB2609';

-- Loyalty: open for sign-ups until the end of November 2027, counting to its end.
update loyalty_program
   set to_date       = date '2027-12-31',
       regis_to_date = greatest(regis_to_date, date '2027-11-30')
 where code = 'TL-Q3';

-- Focus products: the three current ones (15/10–30/11/2026); the older rows are
-- history and stay as they were.
update focus_product
   set to_date = date '2027-12-31'
 where from_date = date '2026-10-15'
   and to_date = date '2026-11-30';

-- The market survey.
update competitor_survey
   set to_date = date '2027-12-31'
 where code = 'KSDT-Q3';

-- Monthly targets, December 2026 to December 2027, as each rep had for November
-- 2026; a month that already has a target keeps it.
insert into sales_target (salesperson_id, period_month, revenue_target, order_target)
select t.salesperson_id, m::date, t.revenue_target, t.order_target
  from sales_target t
 cross join generate_series(date '2026-12-01', date '2027-12-01', interval '1 month') m
 where t.period_month = date '2026-11-01'
on conflict (salesperson_id, period_month) do nothing;

insert into sales_target_product (salesperson_id, period_month, category_id, product_id, target_amount)
select p.salesperson_id, m::date, p.category_id, p.product_id, p.target_amount
  from sales_target_product p
 cross join generate_series(date '2026-12-01', date '2027-12-01', interval '1 month') m
 where p.period_month = date '2026-11-01'
   and not exists (
       select 1 from sales_target_product x
        where x.salesperson_id = p.salesperson_id
          and x.period_month = m::date
          and x.category_id is not distinct from p.category_id
          and x.product_id is not distinct from p.product_id
   );
