-- V14 stamped `self_change_until = starts_at - 24 hours` on every future planned appointment, to stop
-- the portal's read path from writing that value. Stopping the write was right; choosing 24 hours was
-- not. The window is the practice's own setting (24–168 hours), and `ScheduleService.deadline` already
-- falls back to `starts_at - windowHours` when the stamp is null — which is the correct per-therapist
-- answer. So the backfill replaced a right answer with a wrong one: in a practice that asks for seven
-- days' notice, every appointment that existed before V14 stayed movable by the client until the day
-- before. The freeze was working against the therapist who set it.
--
-- Only the rows V14 itself wrote are cleared: a stamp put there afterwards by `freeze()` is a
-- deliberate record of the policy at the time the meeting was made, and that one stands even if the
-- practice later changes its window.
update appointments a
   set self_change_until = null
 where a.status = 'planned'
   and a.starts_at > now()
   and a.self_change_until = a.starts_at - interval '24 hours'
   and a.created_at < (select min(installed_on) from flyway_schema_history where version = '14');
