-- The client's side of the schedule.
--
-- Until now a client could see one line — "next meeting" — and nothing else: not the sessions they
-- had, not what they had paid for, and no way to ask for a different time without writing a message
-- that then had to be read, understood and acted on by hand. This adds the three objects that a
-- schedule a client can actually use is made of.
--
-- Three decisions worth keeping in view:
--   * the deadline for changing a session yourself is frozen on the session, not computed from the
--     current setting — otherwise changing the practice's policy silently moves a date the client
--     was already shown;
--   * how many sessions of a package are used is counted from the appointments that point at it,
--     never stored, because a package is paid before the sessions exist and a stored counter drifts;
--   * a request carries the start time the client saw. If the therapist has moved the session since,
--     the request is about a meeting that no longer exists and is answered with a conflict.

alter table appointments add column version bigint not null default 0;
alter table appointments add column self_change_until timestamptz;
alter table appointments add column session_package_id bigint;

create table session_packages (
    id           bigserial primary key,
    therapist_id bigint not null references therapists (id) on delete cascade,
    client_id    bigint not null references clients (id) on delete cascade,
    payment_id   bigint references payments (id) on delete set null,
    total        integer not null check (total between 1 and 100),
    note         text not null default '',
    expires_on   date,
    created_at   timestamptz not null default now()
);
create index ix_session_packages_client on session_packages (client_id, created_at desc);

alter table appointments add constraint fk_appointments_package
    foreign key (session_package_id) references session_packages (id) on delete set null;
create index ix_appointments_package on appointments (session_package_id);

create table appointment_change_requests (
    id             bigserial primary key,
    therapist_id   bigint not null references therapists (id) on delete cascade,
    client_id      bigint not null references clients (id) on delete cascade,
    appointment_id bigint not null references appointments (id) on delete cascade,
    kind           varchar(12) not null check (kind in ('reschedule', 'cancel')),
    proposed_at    timestamptz,
    seen_starts_at timestamptz not null,
    note           text not null default '',
    status         varchar(10) not null default 'pending'
                   check (status in ('pending', 'accepted', 'declined', 'stale')),
    created_at     timestamptz not null default now(),
    decided_at     timestamptz,
    constraint ck_acr_reschedule_has_time check (kind <> 'reschedule' or proposed_at is not null)
);
-- one pending request per appointment: a double tap returns the row that is already there
create unique index uq_acr_one_pending on appointment_change_requests (appointment_id) where status = 'pending';
create index ix_acr_therapist_pending on appointment_change_requests (therapist_id) where status = 'pending';

-- What a client wants to tell the people who build this. It is not a message to the therapist, and it
-- must not arrive in the conversation: those are two different relationships.
create table product_feedback (
    id           bigserial primary key,
    therapist_id bigint not null references therapists (id) on delete cascade,
    client_id    bigint not null references clients (id) on delete cascade,
    body         text not null,
    page         varchar(64) not null default '',
    created_at   timestamptz not null default now()
);
create index ix_product_feedback_created on product_feedback (created_at desc);
