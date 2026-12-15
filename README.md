# LYRA: a therapist's cabinet with AI-structured session notes

LYRA is a web app a private-practice psychotherapist uses to run their own clients
between sessions, wherever those clients came from (a marketplace, Skype, in person).
The therapist jots raw bullet points or dictates after a session, and an LLM turns them
into a structured clinical note (Protocol, SOAP, DAP or BIRP) that the therapist reviews
and saves. Around that core: treatment goals, PHQ-9 / GAD-7 measures, homework, a
calendar, and a passwordless client portal that works as the app between sessions.
The project explores what it takes to put an LLM inside a product where the data is
sensitive, the cost has to stay tiny, and the feature must keep working when the model
does not.

| Today | Session note (SOAP) |
|---|---|
| ![Today screen: next session, what happened since the last one, the day's appointments](docs/screenshots/today.png) | ![Session: the therapist's raw notes structured into a SOAP note](docs/screenshots/session-note-soap.png) |
| **Client overview** | **Measures (PHQ-9, GAD-7)** |
| ![Client card: risk flags, treatment goals, measures and mood](docs/screenshots/client-overview.png) | ![Measures tab: PHQ-9 and GAD-7 scores with severity bands and history](docs/screenshots/client-measures.png) |

<p align="center"><img src="docs/screenshots/portal-mobile.png" width="300" alt="Client portal on a phone: the day, the line of the day, check-in"><br><sub>Client portal on a phone</sub></p>

The UI is bilingual (Ukrainian and English, with a test that keeps the translation keys in
sync). The screenshots show the English locale with fictional demo data
(`./reseed-demo.sh http://localhost:8810 en`). They were taken without an API key, so the
SOAP note in the second one comes from the local fallback structurer ("Built by: local");
with a key the same button calls the model. No real client data is in this repository.

## The AI part

**What the model does.** After a session the therapist writes or dictates raw notes.
`ProtocolService` sends them to Claude through the official Anthropic Java SDK together
with a short "golden thread" context: a one-line summary of the previous session, the
active treatment goals and the latest measure scores. The model returns the note in the
template the therapist picked, plus a plain-language homework draft for the client.
Only the therapist's own words go in: the client's voice is never recorded or sent.

**Structured output, not text parsing.** Each template is a Java record
(`ProtocolDto`, `SoapDto`, `DapDto`, `BirpDto`). The SDK derives a JSON schema from the
record via `outputConfig(...)`, so the response matches the shape and is deserialized
straight into the record. A refusal stop reason is treated as a failure.
See `backend/src/main/java/app/lyra/kabinet/session/AnthropicProtocolGenerator.java`.

**Fallback heuristic.** The product never depends on the model being available.
`ProtocolService` falls back to `HeuristicProtocol`, a local rule-based structurer that
sorts lines by cue words ("state:", "hypothesis:", "homework:" and their Ukrainian
equivalents), when:

* no API key is configured,
* the therapist turned AI off in settings,
* the monthly cost cap is reached,
* the call fails or times out (45 s timeout, 2 retries).

The response says which path produced the note and why (`llm`, or `heuristic` with
`no_key`, `ai_disabled`, `cap_reached` or `llm_failed`). The therapist always reviews
and saves the note by hand: nothing is auto-published.

**Cost control.** Every call is logged in `ai_usage` with token counts and an estimated
price. The cap is $2 per therapist per month (`app.ai.monthly-cap-usd`); an unknown model
id is priced as the most expensive known one, so the cap trips early rather than late.
Inputs over `app.ai.max-input-chars` are rejected with 422 instead of being truncated.

**Second use.** `NewsSummarizer` uses the same structured-output approach to write
two-sentence summaries (Ukrainian and English) of research news for the therapist's
daily feed. The feed is shared, so this costs one call per item for the whole product,
and it also has a no-AI fallback.

**Tests.** `ProtocolGenerator` is an interface, so integration tests swap the model for a
stub and cover every branch: success with usage recorded, model failure, cap reached,
AI switched off, no key.

## Stack

* **Backend:** Java 25, Spring Boot 4.1 (Web MVC, Data JPA, Security, Validation, Mail),
  PostgreSQL 17, Flyway, Anthropic Java SDK.
* **Frontend:** React 19, TypeScript, Vite, Tailwind v4 design tokens, Radix primitives,
  TanStack Query, PWA (Workbox) with an offline capture queue in IndexedDB.
* **Tests:** 220 backend tests (Spring integration tests against a real PostgreSQL via
  Testcontainers, plus an i18n parity check), 79 Vitest unit tests, and Playwright
  end-to-end tests on desktop and iPhone viewports.

## Architecture in a few lines

* One Spring Boot module, packages by domain (`client`, `session`, `note`, `homework`,
  `goal`, `measure`, `access`, `message`, `method` and more). State and business rules
  live on the backend; the frontend only renders.
* Multi-tenant by `therapist_id` on every client table. Another therapist's object returns
  404, not 403. Each integration test registers its own therapist, so every test is also
  a tenancy check.
* Schema owned by Flyway migrations; Hibernate runs in `validate` mode, so drift fails at
  startup.
* Therapist auth: HttpOnly session cookie instead of JWT, CSRF via Spring Security's SPA
  mode, optional TOTP, login throttling, and an access log of who viewed or exported a card.
* Client portal: a separate frontend bundle opened by a magic link, no password.
  It never sees notes, protocols, intake answers or payments.
* Mail goes through an outbox table, so it commits atomically with the business change.
* Two frontend entries, `index.html` (therapist cabinet) and `portal.html` (client portal);
  Spring serves the built `frontend/dist`.

More: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md),
[docs/ADR-001-backend-stack.md](docs/ADR-001-backend-stack.md),
[docs/APPS.md](docs/APPS.md) (companion app contract).

## Run with Docker Compose

Requires Docker.

```bash
cp .env.example .env    # optional: set KABINET_ANTHROPIC_API_KEY to enable AI notes
docker compose up -d --build
```

Open http://localhost:8810/, register a therapist, and click **Load sample data** in the
empty cabinet for a realistic demo. Without an API key everything works; notes are
structured by the local heuristic.

For anything beyond a local demo, put a TLS-terminating reverse proxy in front of port
8810, set a real `KABINET_DB_PASSWORD` and `KABINET_PUBLIC_BASE_URL`, and set
`KABINET_REGISTRATION_OPEN=false` once your accounts exist.

## Run for development

Requires JDK 25, Node 24 and Docker.

```bash
docker compose -f docker-compose.dev.yml up -d   # PostgreSQL on localhost:5433
cd frontend && npm ci && npm run build            # builds frontend/dist
cd ../backend && ./mvnw spring-boot:run           # http://localhost:8810/
```

Hot reload for the frontend: `cd frontend && npm run dev` (Vite on :5173, `/api` proxied
to :8810).

## Tests

```bash
cd backend && ./mvnw test           # integration tests, needs Docker (Testcontainers)
cd frontend && npm run typecheck    # TypeScript
cd frontend && npm test             # Vitest unit tests
cd frontend && npm run e2e          # Playwright against a running app on :8810
```

## Configuration

All settings are environment variables; see [.env.example](.env.example) and
`backend/src/main/resources/application.yml`.

| variable | default | purpose |
|---|---|---|
| `KABINET_DB_URL` | `jdbc:postgresql://localhost:5433/kabinet` | JDBC URL |
| `KABINET_DB_USER` / `KABINET_DB_PASSWORD` | `kabinet` / `kabinet` | local development credentials only |
| `KABINET_PORT` | `8810` | HTTP port |
| `KABINET_PUBLIC_BASE_URL` | empty | base for magic links and reset links (falls back to the request host) |
| `KABINET_REGISTRATION_OPEN` | `true` | allow self-service registration |
| `KABINET_ANTHROPIC_API_KEY` | empty | enables AI note structuring; without it the local heuristic is used |
| `KABINET_LLM_MODEL` | `claude-sonnet-5` | model for note structuring |
| `KABINET_MAIL_HOST` / `PORT` / `USER` / `PASSWORD` / `FROM` | empty | SMTP; without a host mail only goes to the outbox table and the log |
| `KABINET_APP_POLARIS_URL` / `KABINET_APP_POLARIS_KEY` | empty | optional companion app (a separate project, not in this repo) |
| `KABINET_ALERTS_API_KEY` | empty | optional regional alerts source for the daily feed |

## Companion apps

LYRA can connect a client to a separate mini-app (the first one is a habits and
"kaizen marathon" app) instead of copying its mechanics. LYRA asks the app for an
isolated space per client, hands the client a one-time link, and pulls back only a short
progress line. Notes, protocols and journals never leave LYRA. The contract is described
in [docs/APPS.md](docs/APPS.md); the companion app itself is not part of this repository.

## License

[MIT](LICENSE)
