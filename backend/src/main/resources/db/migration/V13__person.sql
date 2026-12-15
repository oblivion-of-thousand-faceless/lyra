-- One person, several therapists.
--
-- A client card belongs to a therapist: that is the invariant the whole product rests on, and it is
-- what makes "touching another therapist's object returns 404" true. So a person working with three
-- therapists is three cards, and this does not change that. What it adds is a way to say that those
-- three cards are the same human being.
--
-- Two decisions carry the safety of this:
--   * a card's participation is its own revocable row (`person_link`), not a property of the person —
--     leaving one therapist must not be undone by, or affect, the others;
--   * the link is proved by a short-lived one-time code shown inside the *other* card's own session,
--     never by a pasted magic link. A link lives in a mailbox and in browser history; possession of
--     two links proves possession of one mailbox, not that one person is behind both.
--
-- Deliberately absent: any server-side read across cards. The portal for one token still answers with
-- that card and nothing else; a client wanting to see two cards holds two tokens in their own browser.

create table people (
    id         bigserial primary key,
    created_at timestamptz not null default now()
);

alter table clients add column person_id bigint references people (id) on delete set null;
create index ix_clients_person on clients (person_id);

create table person_links (
    id         bigserial primary key,
    person_id  bigint not null references people (id) on delete cascade,
    client_id  bigint not null references clients (id) on delete cascade,
    linked_at  timestamptz not null default now(),
    revoked_at timestamptz,
    constraint uq_person_links_client unique (client_id)
);
create index ix_person_links_person on person_links (person_id);

create table person_merge_codes (
    id         bigserial primary key,
    client_id  bigint not null references clients (id) on delete cascade,
    code_hash  varchar(64) not null,
    expires_at timestamptz not null,
    used_at    timestamptz,
    created_at timestamptz not null default now()
);
create index ix_person_merge_codes_hash on person_merge_codes (code_hash);
