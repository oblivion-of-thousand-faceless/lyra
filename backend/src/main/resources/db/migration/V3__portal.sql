-- LYRA v3: the client portal as an app for the time between sessions — habits, journal, safety plan, the client's own goals.

-- Goals: who created them and whether the client can see them
alter table goals
    add column visible_to_client boolean     not null default false,
    add column created_by        varchar(20) not null default 'therapist';

-- Goal progress rating: who gave it (therapist | client)
alter table goal_updates
    add column rated_by varchar(20) not null default 'therapist';

-- Mood check-ins: tags (emotions/activities, the way Daylio does it)
alter table checkins
    add column tags jsonb not null default '[]'::jsonb;

-- Habits: the client creates them, or the therapist assigns them; the target is days per week
create table habits (
    id            bigserial primary key,
    therapist_id  bigint       not null references therapists (id) on delete cascade,
    client_id     bigint       not null references clients (id) on delete cascade,
    title         varchar(200) not null,
    icon          varchar(8)   not null default '',
    days_per_week integer      not null default 7,
    created_by    varchar(20)  not null default 'client',
    archived_at   timestamptz,
    created_at    timestamptz  not null default now()
);
create index ix_habits_client on habits (client_id);

create table habit_checks (
    id       bigserial primary key,
    habit_id bigint not null references habits (id) on delete cascade,
    day      date   not null,
    constraint uq_habit_day unique (habit_id, day)
);

-- Journal: a free-form entry or a CBT thought record (fields jsonb); private means the therapist cannot see it
create table journal_entries (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    kind         varchar(20) not null default 'journal',
    text         text        not null default '',
    mood         integer,
    tags         jsonb       not null default '[]'::jsonb,
    fields       jsonb,
    private      boolean     not null default false,
    at           timestamptz not null default now()
);
create index ix_journal_client_at on journal_entries (client_id, at);

-- Safety plan (Stanley-Brown): six steps, filled in by the therapist together with the client
create table safety_plans (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null unique references clients (id) on delete cascade,
    sections     jsonb       not null default '{}'::jsonb,
    updated_at   timestamptz not null default now()
);
