-- LYRA v2: the product proper. Additions on top of V1.

-- Therapist: settings, 2FA, email verification
alter table therapists
    add column settings          jsonb       not null default '{}'::jsonb,
    add column totp_secret       varchar(64),
    add column totp_enabled_at   timestamptz,
    add column email_verified_at timestamptz;

-- Client: tags, contacts for reminders, risk, default rate
alter table clients
    add column tags        jsonb         not null default '[]'::jsonb,
    add column email       varchar(254)  not null default '',
    add column phone       varchar(40)   not null default '',
    add column risk_level  varchar(10)   not null default '',
    add column fee_default numeric(10,2),
    add column currency    varchar(3)    not null default 'UAH';

-- Session: note template, risk, finalization, payment
alter table sessions
    add column template     varchar(20)  not null default 'protocol',
    add column risk_level   varchar(10)  not null default '',
    add column risk_note    text         not null default '',
    add column finalized_at timestamptz,
    add column fee          numeric(10,2),
    add column paid_at      timestamptz,
    add column started_at   timestamptz;

-- Homework: client reflection, reminders
alter table homework
    add column reflection       text not null default '',
    add column reflected_at     timestamptz,
    add column reminder_sent_at timestamptz;

-- Appointments (calendar)
create table appointments (
    id               bigserial primary key,
    therapist_id     bigint      not null references therapists (id) on delete cascade,
    client_id        bigint      not null references clients (id) on delete cascade,
    session_id       bigint      references sessions (id) on delete set null,
    starts_at        timestamptz not null,
    ends_at          timestamptz not null,
    status           varchar(20) not null default 'planned',
    kind             varchar(20) not null default '',
    location         text        not null default '',
    note             text        not null default '',
    series_id        bigint,
    reminder_sent_at timestamptz,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);
create index ix_appointments_therapist_starts on appointments (therapist_id, starts_at);
create index ix_appointments_client on appointments (client_id);

-- Treatment goals (the "golden thread")
create table goals (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    title        text        not null,
    description  text        not null default '',
    status       varchar(20) not null default 'active',
    target_on    date,
    closed_at    timestamptz,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create index ix_goals_client on goals (client_id);

create table goal_updates (
    id         bigserial primary key,
    goal_id    bigint      not null references goals (id) on delete cascade,
    session_id bigint      references sessions (id) on delete set null,
    score      integer     not null,
    note       text        not null default '',
    at         timestamptz not null default now()
);
create index ix_goal_updates_goal on goal_updates (goal_id, at);

-- Measures (PHQ-9, GAD-7, custom)
create table measures (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    instrument   varchar(30) not null,
    answers      jsonb,
    score        integer,
    band         varchar(30) not null default '',
    risk_flag    boolean     not null default false,
    filled_by    varchar(20) not null default '',
    requested_at timestamptz not null default now(),
    filled_at    timestamptz,
    created_at   timestamptz not null default now()
);
create index ix_measures_client on measures (client_id, filled_at);

-- Mood check-ins
create table checkins (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    mood         integer     not null,
    note         text        not null default '',
    at           timestamptz not null default now()
);
create index ix_checkins_client on checkins (client_id, at);

-- Documents
create table documents (
    id                 bigserial primary key,
    therapist_id       bigint       not null references therapists (id) on delete cascade,
    client_id          bigint       not null references clients (id) on delete cascade,
    filename           varchar(255) not null,
    mime               varchar(120) not null default '',
    size               bigint       not null default 0,
    storage_key        varchar(80)  not null unique,
    shared_with_client boolean      not null default false,
    uploaded_at        timestamptz  not null default now()
);
create index ix_documents_client on documents (client_id);

-- Payments (bookkeeping, not processing)
create table payments (
    id           bigserial primary key,
    therapist_id bigint         not null references therapists (id) on delete cascade,
    client_id    bigint         not null references clients (id) on delete cascade,
    session_id   bigint         references sessions (id) on delete set null,
    amount       numeric(10,2)  not null,
    currency     varchar(3)     not null default 'UAH',
    method       varchar(20)    not null default '',
    paid_on      date           not null,
    note         text           not null default '',
    created_at   timestamptz    not null default now()
);
create index ix_payments_therapist_paid on payments (therapist_id, paid_on);

-- Password reset
create table password_resets (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    token_hash   varchar(64) not null unique,
    expires_at   timestamptz not null,
    used_at      timestamptz,
    created_at   timestamptz not null default now()
);

-- Outgoing mail: queue and log (dev — log only; prod — SMTP)
create table email_outbox (
    id           bigserial primary key,
    therapist_id bigint       references therapists (id) on delete cascade,
    to_email     varchar(254) not null,
    subject      varchar(300) not null,
    body         text         not null,
    kind         varchar(30)  not null default '',
    status       varchar(20)  not null default 'queued',
    error        text         not null default '',
    sent_at      timestamptz,
    created_at   timestamptz  not null default now()
);
create index ix_email_outbox_status on email_outbox (status, created_at);
