-- Hot paths once a therapist has hundreds of clients: partial and composite indexes for the "Today" and client-list queries.

-- a therapist's active clients — every screen filters on archived_at is null
create index ix_clients_therapist_active on clients (therapist_id) where archived_at is null;

-- a client's latest session (LIMIT 1 by date) without an in-memory sort
create index ix_sessions_client_held on sessions (client_id, held_on desc, id desc);

-- "Today" homework: a single fetch per therapist (open items plus those completed in the last 30 days)
create index ix_homework_therapist_done on homework (therapist_id, done_at);

-- a client's next planned appointment
create index ix_appointments_client_planned on appointments (client_id, starts_at) where status = 'planned';
