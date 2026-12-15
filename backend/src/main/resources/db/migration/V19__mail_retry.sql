-- A failed send used to be final: one SMTP hiccup dropped a password reset or a client's session
-- reminder for good, with nothing reading the failed rows and nobody told. A message now keeps its
-- place in the queue and is tried again, with the wait doubling each time, until it has had six
-- goes over roughly an hour — only then is it out of the queue for good.
alter table email_outbox add column attempts int not null default 0;
alter table email_outbox add column next_try_at timestamptz not null default now();

update email_outbox set status = 'queued', next_try_at = now() where status = 'failed';

drop index if exists ix_email_outbox_status;
create index ix_email_outbox_due on email_outbox (status, next_try_at, created_at);
