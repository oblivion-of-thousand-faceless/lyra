-- The therapist's own space in a companion app: the full product for the person who pays for it.
-- Not a client's space (no client), not a preview (not ephemeral): theirs, opened once, kept for good.
-- The link that opens it is stored, because it is the therapist's own credential to their own space
-- and there is nowhere else for it to live — unlike a client's, which the portal proxy signs for.
create table therapist_spaces (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    app_code     varchar(40) not null,
    space        varchar(80) not null,
    url          text        not null,
    created_at   timestamptz not null default now(),
    unique (therapist_id, app_code)
);
