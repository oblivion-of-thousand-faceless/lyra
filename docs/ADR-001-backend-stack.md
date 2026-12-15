# ADR-001 — Backend stack

**Status:** accepted (2026-09-02, confirmed by product owner).
Full research with sources (Ukrainian): vault note «Вибір технології — дослідження 2026-09-02».

## Context

LYRA is a multi-tenant B2B SaaS for psychotherapists. Traffic per tenant is tiny
(dozens of writes a day), so runtime performance does not discriminate between
mainstream stacks. What does: security maturity (GDPR art. 9 health data, EU
hosting, audit trail), speed of a solo developer working with AI agents, hiring
pool in Ukraine/EU, maturity of the data layer and ecosystem over a 5-year
horizon, upgrade burden, an official Anthropic SDK, and a clean JSON API so the
PWA frontend can later be wrapped with Capacitor.

Candidates evaluated: Spring Boot 4 (Java/Kotlin), Quarkus 3 LTS, Micronaut 4,
NestJS (TypeScript), ASP.NET Core (.NET 10), Go, Django/FastAPI, Phoenix, Rails, Laravel.

## Decision

**Spring Boot 4.x on Java 25, PostgreSQL 17, Flyway, Spring Security, Testcontainers.**

Weighted scoring (security ×3, solo+AI velocity ×3, owner experience ×2, hiring ×2,
data layer ×2, ecosystem ×2, support policy ×1, runtime cost ×1, mobile/shared
code ×1): Spring Boot 73/85, NestJS 70, .NET 66, Django 62, Quarkus 57, Go 45.

* Spring Security is the most complete out-of-the-box security stack for a
  health-data product (sessions, SPA CSRF, OAuth2, method security).
* JPA + Flyway + Testcontainers is the most mature data/testing story among candidates.
* Largest JVM talent pool in the EU; AI assistants perform best on Java among the
  candidates; the owner's strongest stack.
* Quarkus wins only on cold start and memory, which are not criteria here.
* NestJS is the real runner-up (velocity, TS hiring pool, shared language with the
  frontend); it loses on security batteries and data-layer maturity. Triggers to
  revisit: first hires are TypeScript developers, or shared front/back types become critical.

Accepted costs: one planned minor upgrade per year (13-month OSS support window),
~300 MB RSS per instance, frontend in a different language than the backend.

## Consequences

* Keep the current Spring backend; mark this ADR accepted on confirmation.
* Frontend stays vanilla JS PWA until the core hypothesis is validated; then
  TypeScript + Vite + React and Capacitor for app stores — a separate ADR.
* Hosting: Hetzner Cloud (ISO 27001, C5) with Docker Compose and a TLS proxy;
  OVHcloud HDS if enterprise clients require it. No Kubernetes before thousands of tenants.
