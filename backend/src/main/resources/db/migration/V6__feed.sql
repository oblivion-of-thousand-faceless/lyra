-- The feed on the day screen: events where the client lives, plus news from the profession.

-- Events by location: air raid alerts (Ukraine) and natural disasters (GDACS). We keep only the fact and the time,
-- with no link to any person: a client is matched against an event by region_code at query time.
create table region_events (
    id           bigserial primary key,
    source       varchar(20) not null,
    external_id  varchar(120) not null,
    region_code  varchar(16),
    country_code varchar(2)  not null default 'UA',
    kind         varchar(40) not null,
    title        text        not null default '',
    severity     varchar(10) not null default '',
    started_at   timestamptz not null,
    ended_at     timestamptz,
    payload      jsonb,
    fetched_at   timestamptz not null default now(),
    constraint uq_region_events_source_external unique (source, external_id)
);
create index ix_region_events_region on region_events (region_code, ended_at);

-- News from the profession: shared by every therapist, so the translation is done once a day for the whole product.
create table news_items (
    id           bigserial primary key,
    source       varchar(40) not null,
    url          text        not null unique,
    title        text        not null,
    summary_uk   text        not null default '',
    summary_en   text        not null default '',
    published_at timestamptz not null,
    fetched_at   timestamptz not null default now(),
    tags         jsonb       not null default '[]'::jsonb,
    score        integer     not null default 0,
    picked_on    date
);
create index ix_news_published on news_items (published_at desc);
create index ix_news_picked on news_items (picked_on);

-- AI spend is not always attributable to a therapist: translating the news is a system-level cost.
alter table ai_usage
    add column scope varchar(20) not null default 'therapist';
alter table ai_usage
    alter column therapist_id drop not null;
