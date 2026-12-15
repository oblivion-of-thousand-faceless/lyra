-- Habits that belong to a programme an app runs.
--
-- V10 marked the kaizen marathon as delivered by Polaris Atlas and left the rows `MethodService.start`
-- had already created for the runs of it. The portal stopped drawing them today, which made them
-- worse rather than better: invisible, untickable, and still read by the therapist's client card, by
-- the pre-session adherence number and by the export — so their thirty-day rate walks to zero and
-- drags down the figure a therapist reads before a session, for a programme the app is running
-- perfectly.
--
-- Archived, not deleted: what a client ticked is theirs, it belongs in their copy of their own data,
-- and nothing in this product deletes a person's history to tidy a number.
update habits h
set archived_at = now()
from method_runs r
join methods m on m.id = r.method_id
where h.method_run_id = r.id
  and h.archived_at is null
  and m.app_code is not null
  and m.app_code <> '';
