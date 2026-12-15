-- A space the client took over for themselves after the therapist closed access.
--
-- Revoking starts a grace window, and inside it the client may keep the space. Until now that fact lived
-- only in the app: LYRA went on counting the grace days down and then stopped serving the tab, so the
-- person who had just chosen to keep their programme lost the only door to it — everybody reaches an app
-- through LYRA, whether a therapist stands behind them or not.
alter table client_apps add column kept_at timestamptz;
create index client_apps_kept_idx on client_apps (client_id, app_code) where kept_at is not null;
