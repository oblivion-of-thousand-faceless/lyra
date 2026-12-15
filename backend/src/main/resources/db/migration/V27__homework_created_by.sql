-- Who set a task. Homework was only ever the therapist's; a client now keeps a list of their own for
-- any day — the reason to open the portal in the morning (Taras, 2026-09-22). Same table, because to the
-- person it is one list: what is asked of them and what they asked of themselves, on one calendar.
alter table homework add column created_by varchar(20) not null default 'therapist';
alter table homework add constraint homework_created_by_check check (created_by in ('therapist', 'client'));
create index idx_homework_client_due on homework (client_id, due_on);
