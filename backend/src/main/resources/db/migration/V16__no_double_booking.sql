-- Two clients cannot take the same hour.
--
-- The portal checks for a clash before it moves a meeting, but a check is a SELECT: under READ
-- COMMITTED two clients asking at the same moment both read an empty hour and both take it. A review
-- reproduced it on the first attempt — two people, one therapist, one 09:00.
--
-- Deliberately *not* a database exclusion constraint over the whole table. A therapist may double-book
-- on purpose — two people in a group hour, a slot held open beside a call — and taking that away to
-- fix a race in the client's portal would be fixing the wrong thing in the wrong place. The race is
-- closed instead by serialising client-initiated changes on the therapist's own row (see
-- `ScheduleService.clientChange`), which leaves the therapist's calendar entirely theirs.
--
-- What does belong in the schema is that a meeting ends after it begins: everything that reasons about
-- overlap assumes it, and a zero-length or inverted row makes all of it quietly wrong.
update appointments set ends_at = starts_at + interval '50 minutes' where ends_at <= starts_at;
alter table appointments add constraint ck_appointments_span check (ends_at > starts_at);
