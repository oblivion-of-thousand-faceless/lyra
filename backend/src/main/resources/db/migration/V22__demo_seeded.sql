-- Who has demo data, so deleting one account does not empty the shared feed for everyone else.
--
-- `region_events` and `news_items` have no therapist_id — they are shared by every practice on the
-- instance (V6) — and account deletion cleared every row tagged `demo` unconditionally. One therapist
-- removing their own account therefore emptied the news and the regional events of every other. Now the
-- shared rows go only when the account that seeded them leaves and nobody else has any.
alter table therapists add column demo_seeded_at timestamptz;

-- anyone who already has demo clients counts as having seeded it
update therapists t set demo_seeded_at = now()
 where exists (select 1 from clients c where c.therapist_id = t.id and c.note like '%Панічні атаки%');
