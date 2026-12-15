-- Connecting a client to an external mini-app (Polaris Atlas, and others to come).
-- LYRA is the hub: it asks the app to create a space for the client,
-- keeps the link and a short summary of state, and can revoke access.
create table client_apps (
    id           bigserial   primary key,
    therapist_id bigint      not null references therapists (id) on delete cascade,
    client_id    bigint      not null references clients (id) on delete cascade,
    -- the app's code from the registry (polaris_atlas and so on): for now the registry lives in configuration
    app_code     varchar(40) not null,
    -- the space's identifier on the app's side, and the link the client opens it with
    space        varchar(80) not null default '',
    url          text        not null default '',
    created_at   timestamptz not null default now(),
    revoked_at   timestamptz,
    -- the last known state of the programme: we show it to the therapist without sending them into someone else's interface
    progress     jsonb,
    checked_at   timestamptz
);
create index ix_client_apps_client on client_apps (client_id) where revoked_at is null;
create unique index uq_client_apps_live on client_apps (client_id, app_code) where revoked_at is null;
