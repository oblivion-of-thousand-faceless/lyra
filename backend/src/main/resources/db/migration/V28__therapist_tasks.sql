-- The therapist's own list: a thing to do on a day, that is not a note about a client and not a
-- session. «Спитати Оксану про сон» is a note; «оновити договір з клінікою до п'ятниці» is this.
-- (Taras, 2026-09-22.) Not attached to a client on purpose — a task about one goes in their card.
create table therapist_tasks (
    id           bigserial primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    text         varchar(400) not null,
    due_on       date,
    done_at      timestamptz,
    created_at   timestamptz not null default now()
);
create index idx_therapist_tasks_owner on therapist_tasks (therapist_id, due_on);
