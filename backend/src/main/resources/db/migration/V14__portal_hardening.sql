-- Closing what an adversarial review of V12 and V13 found, with live proof for each.
--
-- 1. The portal's read path was writing. `self_change_until` was stamped the first time anybody asked
--    for the schedule, which meant every pre-V12 appointment was written during a GET — and with
--    optimistic locking on the row, nine of ten concurrent portal loads answered 500. The value is
--    backfilled here and computed on read from now on, never persisted from a read.
--
-- 2. The six-digit merge code was globally scoped: the lookup found *any* unused row with that hash,
--    so 10^6 guesses at 750/s swept 45% of the space inside one victim's ten-minute window. The code
--    is now eight base32 characters (10^12), every attempt is counted on the row itself, and a row
--    that has been guessed at five times is dead.
--
-- 3. `clients.person_id` and `person_links` were two sources of truth for the same fact, written by
--    hand in three places. One of them goes.

update appointments
   set self_change_until = starts_at - interval '24 hours'
 where self_change_until is null
   and status = 'planned'
   and starts_at > now();

alter table person_merge_codes add column attempts integer not null default 0;
alter table person_merge_codes alter column code_hash type varchar(64);
create index ix_person_merge_codes_client on person_merge_codes (client_id, expires_at desc);

-- the link between a card and a person lives in person_links, and only there
alter table clients drop column person_id;

-- nothing points at a code that has been used or has expired
delete from person_merge_codes where used_at is not null or expires_at < now();
