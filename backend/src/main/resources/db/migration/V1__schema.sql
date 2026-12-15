-- LYRA: initial schema. PostgreSQL.
-- Every data-bearing table has a therapist_id: multi-tenancy from day one.

create table therapists (
    id            bigserial primary key,
    email         varchar(254) not null,
    password_hash varchar(100) not null,
    name          varchar(200) not null default '',
    lang          varchar(5)   not null default 'uk',
    created_at    timestamptz  not null default now(),
    last_login_at timestamptz
);
create unique index ux_therapists_email on therapists (lower(email));

create table clients (
    id           bigserial primary key,
    therapist_id bigint       not null references therapists (id) on delete cascade,
    name         varchar(200) not null,
    channel      varchar(20)  not null default '',
    status       varchar(20)  not null default 'active',
    started_on   date,
    rate         varchar(100) not null default '',
    frequency    varchar(100) not null default '',
    note         text         not null default '',
    archived_at  timestamptz,
    created_at   timestamptz  not null default now(),
    updated_at   timestamptz  not null default now()
);
create index ix_clients_therapist on clients (therapist_id);

create table sessions (
    id                 bigserial primary key,
    therapist_id       bigint      not null references therapists (id) on delete cascade,
    client_id          bigint      not null references clients (id) on delete cascade,
    held_on            date        not null,
    duration_min       integer,
    raw_notes          text        not null default '',
    protocol           jsonb,
    protocol_generated jsonb,
    protocol_source    varchar(20) not null default '',
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now()
);
create index ix_sessions_client on sessions (client_id);

create table notes (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      references clients (id) on delete cascade,
    session_id   bigint      references sessions (id) on delete set null,
    client_uuid  varchar(36) not null,
    text         text        not null,
    captured_at  timestamptz not null,
    attached_at  timestamptz,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    constraint uq_notes_therapist_uuid unique (therapist_id, client_uuid)
);
create index ix_notes_therapist on notes (therapist_id);
create index ix_notes_client on notes (client_id);
create index ix_notes_session on notes (session_id);

create table homework (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    session_id   bigint      references sessions (id) on delete set null,
    text         text        not null,
    due_on       date,
    done_at      timestamptz,
    done_by      varchar(20) not null default '',
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create index ix_homework_client on homework (client_id);
create index ix_homework_session on homework (session_id);

create table client_access (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    token_hash   varchar(64) not null unique,
    expires_at   timestamptz not null,
    revoked_at   timestamptz,
    last_used_at timestamptz,
    created_at   timestamptz not null default now()
);
create index ix_client_access_client on client_access (client_id);

create table intakes (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null unique references clients (id) on delete cascade,
    request      text        not null default '',
    expectations text        not null default '',
    context      text        not null default '',
    risks        text        not null default '',
    attention    text        not null default '',
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);

create table consents (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    kind         varchar(30) not null,
    note         text        not null default '',
    granted_at   timestamptz not null default now(),
    revoked_at   timestamptz
);
create index ix_consents_client on consents (client_id);

create table ai_usage (
    id            bigserial primary key,
    therapist_id  bigint           not null references therapists (id) on delete cascade,
    session_id    bigint           references sessions (id) on delete set null,
    model         varchar(80)      not null,
    input_tokens  integer          not null default 0,
    output_tokens integer          not null default 0,
    cost_usd      double precision not null default 0,
    created_at    timestamptz      not null default now()
);
create index ix_ai_usage_therapist_created on ai_usage (therapist_id, created_at);

-- Client record access log (the legal framing: "who looked at a record, and when").
-- client_id has no foreign key: the record of a deletion must outlive the client.
create table access_log (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null,
    action       varchar(40) not null,
    ip           varchar(64) not null default '',
    at           timestamptz not null default now()
);
create index ix_access_log_client on access_log (client_id, at);
