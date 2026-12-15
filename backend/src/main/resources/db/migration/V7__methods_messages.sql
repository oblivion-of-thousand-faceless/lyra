-- Methods (the catalogue of programmes a therapist assigns to a client) and messages between sessions.

-- The catalogue is shared by every therapist; the content is day-by-day steps in jsonb, with uk/en texts.
-- price_cents = 0 means free; a paid method requires a licence (method_licenses).
create table methods (
    id          bigserial primary key,
    code        varchar(40)  not null unique,
    kind        varchar(20)  not null default 'marathon',
    title_uk    text         not null,
    title_en    text         not null,
    summary_uk  text         not null default '',
    summary_en  text         not null default '',
    days        integer      not null default 0,
    content     jsonb        not null default '{}'::jsonb,
    price_cents integer      not null default 0,
    currency    varchar(3)   not null default 'UAH',
    author      varchar(120) not null default '',
    published   boolean      not null default true,
    created_at  timestamptz  not null default now()
);

-- A therapist's access to a method: requested means they pressed "Request access", granted means it is open to them.
-- Free methods need no row at all: everyone has access.
create table method_licenses (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    method_id    bigint      not null references methods (id) on delete cascade,
    status       varchar(20) not null default 'requested',
    requested_at timestamptz not null default now(),
    granted_at   timestamptz,
    constraint uq_method_licenses unique (therapist_id, method_id)
);

-- Assigning a method to a client. Day = today − started_on + 1; pausing stops the steps from being materialized.
create table method_runs (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    method_id    bigint      not null references methods (id),
    started_on   date        not null,
    status       varchar(20) not null default 'active',
    finished_on  date,
    created_at   timestamptz not null default now()
);
create index ix_method_runs_client on method_runs (client_id, status);

-- The day's step becomes a piece of homework (or a habit at the start) — the portal and the client record learn nothing new about methods.
create table method_run_steps (
    id          bigserial primary key,
    run_id      bigint      not null references method_runs (id) on delete cascade,
    day         integer     not null,
    homework_id bigint      references homework (id) on delete set null,
    created_at  timestamptz not null default now(),
    constraint uq_method_run_steps unique (run_id, day)
);
alter table habits add column method_run_id bigint references method_runs (id) on delete set null;

-- Messages between therapist and client: nothing but the text the two of them wrote to each other.
-- Notes, protocols and payments never end up here.
create table messages (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    sender       varchar(20) not null,
    body         text        not null,
    sent_at      timestamptz not null default now(),
    read_at      timestamptz
);
create index ix_messages_thread on messages (client_id, sent_at desc);
create index ix_messages_unread on messages (therapist_id, sender) where read_at is null;
