-- Accepting a request and declining it were two writers with nothing between them.
--
-- The therapist's row is locked while a request is accepted, so two accepts cannot both apply — the
-- appointment's own `version` catches the second. A decline took no lock and touched no versioned
-- row, so accept-then-decline (two open tabs, two clicks, a slow network) both committed: the meeting
-- moved, while the request read `declined` and the therapist's screen said it had been refused.
--
-- A version on the request itself makes the second answer a 409 instead of a silent contradiction.
alter table appointment_change_requests add column version bigint not null default 0;
