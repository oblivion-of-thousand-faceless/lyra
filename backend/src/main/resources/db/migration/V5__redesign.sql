-- Practice redesign, phase 1: the client's city (for the event feed), the note kind, the amount paid for a session.

-- The city is needed to match a client with events happening where they are (air raid alerts, natural disasters).
-- region_code is filled in by the backend from a lookup table; for an unknown city it stays null.
alter table clients
    add column city         varchar(120) not null default '',
    add column country_code varchar(2)   not null default 'UA',
    add column region_code  varchar(16);

-- kind: note is an ordinary thought, memo is the therapist's own "remember this next time" reminder.
-- A memo never reaches the session protocol or the input to generation.
alter table notes
    add column kind varchar(20) not null default 'note';
create index ix_notes_client_kind on notes (client_id, kind);

-- The amount the therapist actually received for the session; paid_at already exists.
alter table sessions
    add column paid_amount numeric(10, 2);
