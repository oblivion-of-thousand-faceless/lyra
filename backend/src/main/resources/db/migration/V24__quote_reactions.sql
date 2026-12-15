-- What a client thought of the day's words.
--
-- The catalogue itself is a resource in the repository (`quotes.json`): it is content, it is versioned
-- with the code, and a migration per new sentence would be the wrong tool. What belongs to a person is
-- only this — which lines they kept and which they waved away — and it is what the next day's choice is
-- made from. One row per (client, quote): a second tap replaces the first, it does not pile up.
create table quote_reactions (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    quote_code   varchar(24) not null,
    reaction     varchar(8)  not null check (reaction in ('like', 'dislike')),
    at           timestamptz not null default now(),
    unique (client_id, quote_code)
);
create index idx_quote_reactions_client on quote_reactions (client_id);
