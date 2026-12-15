-- What the client changed without asking.
--
-- Inside the practice's window a client moves or cancels a meeting themselves, and until now that
-- happened silently: the calendar changed under the therapist and nothing anywhere said so. A change
-- to next Tuesday is invisible on a day screen that shows today.
--
-- It is recorded in the same table as a request, because that is what it is — a request the policy
-- answered on the therapist's behalf — with a flag saying nobody had to answer it by hand.
alter table appointment_change_requests
    add column self_service boolean not null default false,
    add column seen_by_therapist_at timestamptz;

create index ix_acr_self_service on appointment_change_requests (therapist_id, decided_at desc)
    where self_service and seen_by_therapist_at is null;
