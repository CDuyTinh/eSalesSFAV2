-- =============================================================================
-- Turn off the Công việc sheet's "Thông tin thị trường" entry.
--
-- The menu was seeded from the legacy one (20260816090000_menu_config.sql),
-- MARKET_INFO under TASKS included. No release of the app has a screen for it
-- outside a visit, so the sheet shows it with a padlock and a "not in this
-- version" dialog — a dead tile in front of every rep.
--
-- Market information itself is not lost: it is the `market_info` step of a
-- visit (sales_step), which the app has and which stays on. Switch this entry
-- back on in the same way, with no release, once a build can open it.
-- =============================================================================

update menu_item
   set is_active = false
 where code = 'MARKET_INFO'
   and parent_code = 'TASKS';
