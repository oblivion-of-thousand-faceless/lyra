-- A method can be delivered by a companion app instead of by steps inside LYRA. The kaizen marathon is
-- the first: it is what Polaris Atlas is about, and keeping a second copy of it here devalued the app
-- and duplicated the client's tasks (Taras, 2026-09-18).
alter table methods add column app_code varchar(40) not null default '';

update methods set app_code = 'polaris_atlas' where code = 'kaizen21' and therapist_id is null;
