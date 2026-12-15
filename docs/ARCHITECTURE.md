# LYRA architecture

This document explains **why** things are built the way they are. The code shows
*how*; this is for the decisions that will be hard to reconstruct from the code
in a year. Conventions: state logic lives on the backend, the frontend only draws;
data lives in the database, not in code; look is separated through CSS variables;
every non-trivial construct has a "why" comment (in Ukrainian, per project rule:
docs in English, comments in Ukrainian).

## Stack and layout

* `backend/` — Spring Boot 4.1 on Java 25. One Maven module, packages by domain
  (`client`, `note`, `session`, `homework`, `access`, `intake`, `export`, `audit`,
  `therapist`), plus `config` and `common`. Entities are plain JPA classes without
  relationships — every row carries `therapist_id`/`client_id` as columns and the
  database enforces cascades. That keeps queries explicit and avoids lazy-loading traps.
* `frontend/` — React 19 + TypeScript + Vite. `index.html` is the therapist cabinet,
  `portal.html` the client portal (a separate bundle that never contains cabinet code).
  Spring serves `frontend/dist` and returns `index.html` for any extension-less path
  outside `/api`, `/c`, `/actuator` so React Router deep links work.
* PostgreSQL 17, schema owned by Flyway (`db/migration/V1__schema.sql`); Hibernate runs
  with `ddl-auto: validate`, so an entity that drifts from the schema fails at startup
  instead of silently working in tests and breaking in production.
* Tests are Spring Boot integration tests over MockMvc against a **real PostgreSQL**
  started by Testcontainers. Each test registers its own therapist, so isolation comes
  from multi-tenancy rather than from truncating tables — and every test doubles as a
  tenancy check.

## Security

* **Session cookie, not JWT.** `HttpOnly`, `SameSite=Lax`; an XSS cannot exfiltrate it.
  Login is JSON (`/api/auth/login`), the session id is rotated on login, failed logins
  are throttled per (email, ip).
* **CSRF** via Spring Security's `csrf.spa()`: cookie `XSRF-TOKEN` mirrored into the
  `X-XSRF-TOKEN` header by `frontend/js/api.js`. A small filter touches the deferred token
  so the cookie exists after the very first GET. The client portal is excluded — it has
  no session; the URL token is the credential.
* **Unauthenticated `/api/**` → 401 JSON**, never a redirect; the SPA shows the login view.
* **CSP** `script-src 'self'` — no inline scripts anywhere (service-worker registration
  moved into `app.js`); inline *styles* stay allowed because templates use them.
* Passwords hashed with the delegating encoder (bcrypt). Registration is open by default
  (`KABINET_REGISTRATION_OPEN`) because the product sells self-service.
* **Access log** (`access_log`): who viewed, exported, deleted a card or issued a link.
  `client_id` there is deliberately not a foreign key so the deletion record outlives the client.

## The product in one sentence

A therapist runs **their own** clients between sessions — quick notes, session
protocols, homework — regardless of where the client came from. The core is
**capture fast, file later**: a thought is saved from the home screen without
picking a client and attached to one later with a single tap.

## Data model

```
Therapist                       one per install today; therapist_id on every table
  ├── Client                    name/alias is the only required field
  │     ├── Intake              one row, all fields optional
  │     ├── Session             held_on, raw_notes, protocol, protocol_generated
  │     │     └── Homework      session_id is SET NULL on delete — tasks outlive sessions
  │     ├── ClientAccess        magic-link: sha256 of the token, expires_at, revoked_at
  │     └── Consent             append-only log of granted/revoked consents
  ├── Note                      client_id NULL = "unfiled"; client_uuid for offline idempotency
  └── AiUsage                   per-call cost log, enforces the $2/month cap
```

Decisions worth defending:

* **`Note` is independent of `Client`.** That is the product. A note is created
  with `client_id = NULL` and later attached. If notes were a child of sessions
  or clients, the five-second capture would need a picker first.
* **`Note.client_uuid` + unique `(therapist_id, client_uuid)`.** The frontend
  generates the id. Offline notes are queued in `localStorage` and sent in a
  batch when the network is back; re-sending after a lost response never
  duplicates a thought. `POST /api/notes/batch` returns per-item results so one
  bad item doesn't block the queue.
* **`Session.protocol` is JSON, not six columns.** The section list will change
  after the next interviews; a schema migration per change is the wrong cost.
  `protocol_generated` is stored next to `protocol` so the therapist always sees
  what the structured text was made from. Regeneration never overwrites a
  non-empty `protocol` unless `?overwrite=true`.
* **`Homework` is its own entity**, not a session field: it lives between
  sessions, has its own state (`done_at`, `done_by`), and survives deleting the
  session it came from.
* **`ClientAccess` stores only a hash.** A leaked database yields no links.
  Tokens are 32 random bytes; brute force is not a concern, so there is no
  rate limiting on the portal. Expiry and revocation are separate columns so the
  therapist's list shows *why* a link stopped working.
* **`Consent` gates nothing.** GDPR art. 7(4): consent that is a condition of
  service is not freely given. The table is a log for the therapist (the data
  controller); no code path reads it to enable or disable a feature. The test
  `test_everything_works_without_any_consent` pins this.
* **`therapist_id` everywhere.** `CurrentTherapist` is the only place that reads the
  security context; controllers ask it for the id and every repository call is scoped.
* **Timestamps are `timestamptz` ↔ `java.time.Instant`**, serialised as ISO-8601 with `Z`.

## Protocol generation

```
therapist dictates (browser Web Speech API) or types bullets
        ↓  raw_notes  (+ notes attached to the session)
  session/ProtocolService.generate()
        ├── no API key / monthly cap reached / LLM error → HeuristicProtocol
        └── otherwise → AnthropicProtocolGenerator (official Java SDK, structured output)
        ↓
  protocol_generated (always) → protocol (only if empty or overwrite)
        ↓
  therapist edits and saves — mandatory step, no auto-publish
```

* **Only the therapist's notes go in.** The client's voice is never recorded
  (cost, law, and 10 of 18 clients are off any platform).
* **Dictation is the browser's Web Speech API**, not a server transcription:
  free, no audio leaves the app's server, works on Chrome/Safari. In Firefox the
  mic button simply does not render.
* **Cost cap.** Every LLM call writes `ai_usage` with an estimated cost;
  `app.ai.monthly-cap-usd = 2.0` per therapist. Above the cap the heuristic takes over
  and the UI says so. Default model `claude-sonnet-5` (~$0.01 per session at
  ~1.5k input / 600 output tokens → ≈ $0.7 for 72 sessions). Unknown model ids
  are priced as the most expensive known one so the cap trips early, not late.
* **Structured output** via the SDK's `outputConfig(ProtocolDto.class)`: the schema is
  derived from the record, the response is guaranteed to match, no parsing heuristics.
  `ProtocolGenerator` is an interface so tests swap it with a mock. Inputs over
  `app.ai.max-input-chars` are rejected with 422, never truncated.

## Client portal

`GET /c/{token}` serves `portal.html` — a separate page that loads `portal.js`
only, never the therapist shell. It talks to `/api/portal/{token}` exclusively
and receives only what the client may see: homework, requested measures, check-ins,
habits, goals marked `visible_to_client` (or created by the client), journal
entries, the safety plan, upcoming appointments, shared files, and a `stats` block
(activity streak, active days, tasks done, habit rate). `AccessTest.portal_shows_only_homework`
asserts that notes, raw notes, protocol text, intake, `done_by`, and `session_id`
never appear; `PortalV3Test` asserts hidden goals stay hidden and private journal
entries never reach the therapist. The service worker skips `/c/` so the portal is
never cached. The client's device date is passed as `?today=` so streaks and
week strips follow the client's clock, not the server's.

Portal v3 (`V3__portal.sql`): `habits` + `habit_checks` (unique per day; a tap
toggles; allowed for today and up to 7 days back), `journal_entries` (`kind`
journal | thought | gratitude, `fields` jsonb for the CBT thought record,
`private` hides the entry from the therapist entirely), `safety_plans` (one per
client, seven Stanley-Brown sections in jsonb), `goals.visible_to_client` /
`goals.created_by`, `goal_updates.rated_by`, `checkins.tags`. Streak logic lives
in `HabitService` and is deliberately soft: a missing check today does not break
the streak until tomorrow (no punishment).

## Product surface (v2)

Feature set was chosen after a competitor review (SimplePractice, TherapyNotes, Jane,
Quenza, Upheal, Blueprint, Carepatron, WriteUpp, Cliniko, Elefant…): what therapists
praise, what they complain about, and what none of them do for clients that came from
outside a marketplace. The category-wide complaints we design against: "too many
clicks", no autosave, notes shaped like billing records, AI notes that see one session
only, weak mobile apps, stacked pricing.

* **Today** — appointments of the day, quick capture, unfiled thoughts, homework to
  discuss (completed by the client since the last session), overdue homework and a
  *needs attention* list computed on the backend (`DashboardController`): high risk,
  a concerning answer on a measure, a score that got ≥5 points worse, an active client
  with no session for 30+ days and nothing scheduled.
* **Client** — header with summary stats, then tabs: overview (timeline of everything +
  active goals + latest measures + mood), sessions, notes, homework, goals, measures,
  files, intake, access, billing, audit.
* **Session** — raw notes (typed or dictated with the browser's Web Speech API) →
  structured note in the chosen template (Protocol / SOAP / DAP / BIRP). Generation
  gets the *golden thread* as context: previous session, active goals, latest measures.
  Generated text is kept separately and never overwrites edits. Autosave with a local
  draft; a signed note is locked. Goal progress (0–10) and homework are rated/created
  from the session so notes, goals and homework stay linked.
* **Measures** — PHQ-9 and GAD-7 (public domain) plus a 0–10 wellbeing scale; the
  therapist enters or requests, the client fills in the portal; item 9 of PHQ-9 > 0
  flags risk and raises the client's risk level.
* **Calendar** — week/day, weekly series, statuses, "open session" from an appointment,
  email reminders N hours before (`Jobs`), respecting the therapist's working hours.
* **Portal** — magic link only; five tabs: Today (mood with tags, today's habits,
  open tasks, next session), Tasks & goals (reflection on completion; own goals and
  shared ones with 0–10 self-rating), Habits (week strip, streak, 5-week grid,
  days-per-week target), Journal (daily prompt, free entry, three good things, CBT
  thought record with before/after intensity, "only for me"), Progress (streak,
  active-day calendar, mood over 60 days, tags alongside good/low moods). "I'm
  struggling right now" opens hotlines and the safety plan from any tab.
* **Therapist side of the portal** — Habits / Journal / Safety tabs in the client
  card, client goals and self-ratings in Goals, journal entries in the timeline,
  "clients' journal this week" on Today, attention rules `mood_low_3` and
  `safety_plan_missing`.
* **Settings** — practice defaults, theme, 2FA (TOTP), password change/reset by email,
  full account export, account deletion, retention (auto-archive finished clients).

## Frontend

* **Server state via TanStack Query**, keyed in `lib/queries.ts`; mutations invalidate
  the keys they touch. Screens are thin: rules live on the backend.
* **Five screens, not fourteen tabs.** The day screen leads with the next appointment
  and its preparation; the client card has Overview, Sessions, Between sessions,
  Measures and Profile. Old `?tab=` values still work: they resolve to the page that
  now holds that content and scroll to it, so bookmarks and links keep working.
* **Unsaved text survives everything.** `useAutosaveForm` keeps a draft in
  `localStorage` whenever a form differs from the server state, autosaves with a
  debounce, and prefers the draft on next render. Quick capture keeps `lyra.captureDraft`.
* **Design tokens** are CSS variables (`styles/index.css`) exposed to Tailwind v4 via
  `@theme inline`; light HERE-like palette by default, dark by system or explicit choice.
  Base element styles sit in `@layer base` so utilities keep precedence.
* **Accessibility:** every `Field` associates its label with the control, dialogs are
  Radix (focus trap, Escape), keyboard shortcuts `n` (capture) and `⌘K` (search).
* **CSP `script-src 'self'`** — no inline scripts; the service worker is registered from
  `main.tsx`; QR for 2FA is generated client-side into a data: image.
* **Search is client-side for clients** (dozens of rows, instant filter) and
  server-side for notes (`?q=`), debounced. The server compares lower-cased
  strings in Java: a therapist has dozens of rows, not millions, and it keeps the
  behaviour identical for Cyrillic and Latin.
* **i18n**: all UI strings in `js/i18n.js`, `uk` and `en`;
  `I18nParityTest` fails on any key present in one dictionary only, on empty
  strings, on duplicate keys, and on placeholder mismatches. User content is
  never translated.
* **PWA**: Workbox precaches the shell, never `/api` or `/c/`. Offline capture works
  through `lib/offline.ts` (IndexedDB queue, idempotent `client_uuid`, batch sync on
  reconnect), not through cached API responses.

## Day feed and regional events

`GET /api/feed` answers the day screen with one row per active client plus a shared
news list. A row has three layers: what looks worrying (`AttentionService` rules),
what the client did since the last session, and what to read before the next one.
`FeedService` builds the row and `DashboardController` reuses it for
`next_appointment.prep`, so the therapist learns to read one block, not three.
Everything is computed with list-wide aggregates — no per-client queries.

`region_events` holds air-raid alerts (alerts.in.ua) and disasters (GDACS) with no
link to any person: a client is matched to an event by `region_code` in the query,
so the table carries no personal data. Ukraine is matched by oblast because that is
how alerts arrive; other countries by country code, because we do not know their
administrative divisions. An empty response from a source closes open events; a
missing response changes nothing — silence on the network is not proof of silence
in the sky.

`news_items` is shared across all therapists, so the daily pick (3–5 items, quotas
of at least one Ukrainian, at most two per source) is summarised once for the whole
product. That cost is written to `ai_usage` with `scope = 'system'`, keeping the
$2 per-therapist cap untouched. Without an API key the fallback keeps the first two
sentences of the original — never invented text. `SyndicationParser` reads RSS 2.0,
RSS 1.0 (RDF) and Atom with DTDs disabled; a broken feed yields an empty list rather
than an exception, so one bad source cannot stop the rest.

## Methods and messages (2026-09-16)

* **Session notes are not signed.** "Sign & lock" exists in US products because a
  progress note is a legal record for insurers and courts. A private-practice
  psychologist in Ukraine or the EU writes notes for themselves, so LYRA has no
  finalize step and no session timer (Meet/Zoom own the clock). The home screen
  flags *sessions without a note* instead: a session was held and nothing was
  written (`SessionService.hasNote`, `notes_missing` in `/api/today`).
* **Methods** are a catalogue (`methods`, steps per day as jsonb in uk/en). A row with
  `therapist_id is null` belongs to the LYRA catalogue and is visible to everyone;
  a row with an owner is that therapist's private method, editable only by them.
  A catalogue method the therapist has access to can be **copied** into a private one
  (`copied_from` keeps the link); the copy is independent.
  Paid methods need a `method_licenses` row (`requested` → `granted`); free ones
  are open to every therapist. Assigning one creates a `method_runs` row; the
  step of the day is materialised **exactly once** into ordinary homework
  (`method_run_steps`) when the portal or the client card is read, or by the
  06:05 job. Habits defined by a method are created at start and removed with the
  run; the client can track them but cannot rename, hide or delete them (403).
  The portal receives an extra `methods` block — run id, day, and the ids of the
  habits and homework that belong to the run — and renders the programme as one
  screen: day counter, rules with checkmarks, step of the day, grid of all days.
  Those habits and tasks are hidden from the plain lists so nothing appears twice.
* **Messages** live in Postgres (`messages`: therapist, client, sender, body,
  read_at). Live updates go over SSE (`/api/messages/stream` for the therapist,
  `/api/portal/{token}/messages/stream` for the client) through `MessageHub`;
  the UI also re-polls every 30 s in case a stream dropped. The portal shows the
  therapist's working hours next to the thread; notes, protocols and payments
  never enter a conversation.

## Companion apps (2026-09-17)

LYRA is the hub of a small constellation: a therapy method that deserves its own
product lives as a separate app, and LYRA connects a client to it instead of
copying its mechanics. The first one is POLARIS Atlas (habits, kaizen marathon).

* **Registry** — `app.apps` in `application.yml`: code, name, summary, base URL and
  a service key. An app without a key is visible but cannot be connected.
* **Connecting** — `POST /api/clients/{id}/apps` asks the app for an isolated
  *space* for this client and stores the returned one-time link in `client_apps`.
  The client opens that link from the portal; the app turns it into a cookie.
* **Setting it up** — the same call carries `capabilities` (what the client may do
  inside the app) and `setup` (what the therapist prepares — for POLARIS, starting the
  marathon right away). Both are the app's own vocabulary: LYRA passes them through and
  never interprets them. `PATCH /api/client-apps/{id}/capabilities` changes the rights
  later, and the answer is what the client card shows as chips.
* **Progress** — LYRA pulls a narrow summary (programme name, day, length,
  adherence) at most every five minutes, or on demand from the client card.
  Notes, protocols and journals never leave LYRA, and the app never sees them.
* **Revoking** — `DELETE /api/client-apps/{id}` closes access and marks the link
  revoked. The app then starts a grace window (three days in POLARIS): the client
  keeps working, sees how many days are left and can take the space over for good.
  A window that runs out locks the app but keeps the data for thirty more days.
  The portal keeps showing the app for those three days — with the countdown and the
  day of the programme the client had reached — because that is where the client
  actually is when therapy ends.
* **Re-opening** — connecting the same app again finds the revoked link and asks the
  app to re-open *that* space rather than creating a new one, so a client who returns
  continues from the same day. If the app has already deleted the space, a fresh one
  is created.
* **Inside the portal** — the client opens the app as a tab, not as another website. LYRA proxies it
  under its own origin (`PortalAppProxy`), adds the space token as a header on the server, and
  refuses the app's service API on that route. The app gives up its own chrome (`?embed=1`) and
  reports its sections, its route and its height; the portal draws the switcher and sizes the frame.
* **Closing the work** — `POST /api/clients/{id}/close` with a word and a plan for a hard day. The
  client keeps everything; the portal's home becomes what they kept, and the therapy folds into an
  archive that never announces itself. `reopen` brings it all back.
* **Two funnels** — LYRA is sold to therapists; the apps a therapist hands out keep
  working for the client after therapy ends, on their own plan. That is why access has
  a life cycle instead of an on/off switch, and why nothing is deleted the moment a
  therapist stops paying attention.
* Java's HTTP client must be pinned to HTTP/1.1: its default HTTP/2 upgrade makes
  uvicorn answer 400 and the app look unreachable.

## Time zones

The cabinet computes schedules in the therapist's zone while the browser may sit
anywhere. `lib/tz.ts` holds that zone (from settings, falling back to the browser's)
and converts both ways: `inZone` for display, `fromZone` for what the therapist types.
Formatting, the calendar grid, "today/yesterday" comparisons and week bucketing all
go through it. Unit tests run under `TZ=Europe/Madrid` on purpose — the mismatch
between the two zones is exactly what used to break.

## Migrations

Flyway runs on startup (`V1__schema.sql` and onwards); Hibernate validates the
entities against the result. A new column is a new `V<n>__*.sql` file plus the
entity field — nothing else. `V5__redesign.sql` added the client's city and region,
the note kind (`note` / `memo`) and the amount paid per session; `V6__feed.sql`
added `region_events`, `news_items` and the `scope` column on `ai_usage`.

One trap worth recording: `char(2)` in PostgreSQL reports itself as `bpchar` and
fails Hibernate validation — country codes use `varchar(2)`.

## Deployment

`Dockerfile` is a three-stage build (Vite → Maven → JRE 25 + jar + `frontend/dist`).
`docker-compose.yml` runs PostgreSQL and the app; put a TLS proxy in front.
`docker-compose.dev.yml` starts only the database for local development.

## Not in MVP (on purpose)

Payments, video calls, scheduling, chat, native apps, multi-therapist cabinets,
analytics. Full-session transcription is a future paid tier, not a default.

## Scaling

Question checked on 2026-09-07: 10 000 therapists × ~10 clients (100 000 clients).

**Load model.** ~7 000 active therapists/day × ~300 requests (dashboard, client
cards, note autosave) plus ~30 000 portal visitors × ~15 requests ≈ 2.5 M
requests/day, ~70 rps average, **~350 rps at peak**; ~40 000 AI generations/day
(3–8 concurrent calls of 5–15 s).

**Measured** on a developer laptop (dev JVM via `mvnw spring-boot:run`, Postgres
in Docker, ApacheBench, 50 concurrent, demo data, 0 failed requests):

| Endpoint | req/s | p50 | p99 |
|---|---|---|---|
| `GET /api/today` (heaviest: attention rules) | 1 615 | 30 ms | 56 ms |
| `GET /api/clients` | 576 | 85 ms | 156 ms |
| `GET /api/clients/{id}/goals` | 4 845 | 9 ms | 21 ms |
| `GET /api/portal/{token}` | 1 254 | 36 ms | 67 ms |

Peak load is below the throughput of the *heaviest* endpoint on one laptop, so a
single properly sized instance (4 vCPU / 8 GB, packaged jar) carries 10k×10 with
headroom. The real constraint is availability, not throughput: one process is one
point of failure, and four pieces of state live in that process.

**Blockers for running N instances, with the fix and its size:**

1. HTTP sessions in Tomcat memory → Spring Session JDBC (one dependency, one
   table) or Redis; sticky sessions on the balancer as a stopgap. ~0.5 day.
2. `@Scheduled` jobs run on every instance → `app.jobs-enabled` already exists:
   enable it on one worker only (no code); ShedLock later. 0–0.5 day.
3. `LoginThrottle` is a `ConcurrentHashMap` → the limit weakens N-fold; move the
   counter to Redis or a table. ~0.5 day.
4. Files on local disk → an S3/MinIO adapter in `StorageService`, the only place
   that touches the disk. ~1 day.
5. Hikari pool defaults to 10 → 20 per instance; PgBouncer beyond ~5 instances.
6. ~~Hot spots: `/api/today` and the client list issued ~6 queries per client,
   some loading full histories; the portal wrote `last_used_at` on every GET.~~
   Fixed 2026-09-07: summaries are computed with per-list aggregates (`group by`,
   `distinct on`, a window function) so both screens cost six queries regardless
   of client count; `last_used_at` is written at most every 5 minutes; V4 adds
   partial/composite indexes. Measured with 200 active clients, p50: today
   250 → 16 ms, client list 845 → 16 ms.
7. The Anthropic call runs on the request thread (5–15 s) →
   `spring.threads.virtual.enabled=true` (Java 25, one line); a generation queue
   later.
8. Observability: Actuator is there → Prometheus/Grafana, structured logs with a
   request id. ~1 day.

**Data growth per year at 10k×10:** ~15 M sessions (~60 GB with protocol jsonb),
~20 M notes (~10 GB), ~40 M check-ins / habit checks / journal rows (~5 GB) —
about 100 GB of relational data, all hot reads indexed by `client_id` or
`therapist_id`. Monthly partitioning of sessions/check-ins becomes worthwhile past
~100 M rows. Documents (~500 GB) belong in object storage.

**Target topology** keeps the modular monolith: CDN + load balancer → N stateless
instances → PostgreSQL primary (+ read replica, PgBouncer), Redis (sessions,
throttle, locks), S3 (files); the same jar as a worker with `jobs-enabled=true`
draining a queue for AI generations and email. Nothing needs rewriting: every
table carries `therapist_id`, every request checks ownership, and each of the four
in-process states has a standard Spring-ecosystem replacement.

**Archive vs. delete.** `clients.archived_at` takes a client out of every working
screen and rule (Today, list, tags, attention, reminders) — all of them filter
`archived_at is null`, backed by a partial index — while the card, history and
search keep working and un-archiving is one click; the retention job archives
finished clients automatically. "Delete client" is a real GDPR erasure: the DB
cascades through all 22 dependent tables and the code removes the client's files
from disk (covered by `DocumentBillingTest.deleting_client_removes_files_from_disk`);
the access log keeps only the fact of deletion. Account deletion does the same for
the whole cabinet. Time-based partitioning (sessions, check-ins, habit checks by
month) is the next step past ~100 M rows and needs no code changes.
