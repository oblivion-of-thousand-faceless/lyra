-- The end of the work is an event, not a silence. A therapist closes the episode with a short note and
-- a plan for a hard day; the client's portal then shifts its focus to what they keep, while everything
-- from the therapy stays readable in an archive (Taras, 2026-09-19).
alter table clients
    add column closed_at timestamptz,
    add column closing_note text not null default '',
    add column closing_plan text not null default '';

update clients set closed_at = updated_at where status = 'finished';
