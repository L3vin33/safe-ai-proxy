# ADR 004: Server-Side Thymeleaf and Zero-Setup Demo Mode

- **Status:** Accepted
- **Date:** 2026-12-27

## Context
A privacy gateway processing untrusted user text, PDF extracts, and cloud-AI responses has a strict attack surface requirement: XSS payloads inside analyzed texts must never execute, and the app should remain auditable and runnable without Node toolchains, CDNs, Docker, or a local GPU.

## Decision
Use server-side rendered Thymeleaf paired with a zero-setup `demo` profile:
- **SSR UI & Local Assets:** Render all workflows (`/`, `/dashboard`, `/eval`) server-side with Thymeleaf and locally bundled Bootstrap `5.3.8` WebJars (`webjars-locator-lite`, versionless asset paths). Keep custom styles in `static/css/app.css` (including fixed width helpers `.sap-w-0`..`.sap-w-100` for dashboard bars) and strictly optional progressive enhancement in `static/js/app.js` (IIFE, storing only `"light"`/`"dark"` in `localStorage`, copy buttons, and text-selection helper).
- **Automated XSS & CSP Hygiene:** Enforce `0 th:utext`, `0` inline scripts/event handlers/`javascript:` URLs, `0` inline CSS/`th:style`, and `0` external CDN links on both raw templates and rendered HTML via Jsoup-based `TemplateHygieneTest`.
- **Zero-Setup `demo` Profile:** Under `@Profile("demo")`, activate `DemoLlmEntityDetector`, in-memory H2, and idempotent `DemoAuditDataSeeder` (`safeaiproxy.audit.demo-seed=true`, overridden to `false` with random unique DBs in test resources). GitHub Actions CI explicitly runs both the default suite and `SPRING_PROFILES_ACTIVE=demo`.

## Consequences
- Core privacy workflows function cleanly even with JavaScript disabled and without outbound network access.
- Reviewers and CI can evaluate the full workbench, PDF flow, dashboard, and evaluation suite with a single command and no GPU or Docker setup.
