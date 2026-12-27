# ADR 003: RAM-Only Sessions and Zero-Plaintext Audit Log

- **Status:** Accepted
- **Date:** 2026-12-27

## Context
SafeAIProxy processes sensitive texts and PDFs before users share pseudonymized versions with external cloud AIs. Persisting original inputs, reversible mappings, or PDF filenames in a database, session cookie, or log file would create a secondary high-value data leak.

## Decision
Enforce a strict separation between volatile session state and persistent telemetry:
- **RAM-Only Sessions (`InMemorySessionStore`):** Plaintext inputs, detected spans, and `[TYPE_N]` mappings live exclusively in RAM guarded by a `ReentrantLock`, with a configurable sliding TTL (`safeaiproxy.session.ttl`, default `30m`), a capacity cap (`safeaiproxy.session.max-sessions`, default `500` with expired-purge before oldest-first eviction), and explicit immediate deletion (`POST /session/delete`). `HttpSession` holds only an opaque session UUID.
- **Safe Pseudonymization & Re-Hydration:** `Pseudonymizer` applies type-aware normalization, skips indices already appearing literally as `[TYPE_N]` in input text (collision protection), and preserves mappings across multi-turn analyses. `Rehydrator` executes a single non-recursive pass (preventing placeholder injection) and reports unknown/hallucinated placeholders as warnings.
- **Zero-Plaintext Audit Log:** Flyway (`V1__audit_log.sql`) and Spring Data JDBC store strictly aggregated metadata in H2 (`audit_log` + `audit_log_entity_counts`: timestamp, policy profile, detection mode, source type `TEXT`/`PDF`, char/entity/edit counts, duration). No plaintext, mappings, PDF filenames, or driver exception messages are stored or logged, and the H2 web console stays disabled in all profiles.
- **In-Memory PDF Extraction:** `PdfBoxTextExtractor` (Apache PDFBox `3.0.8`) parses PDFs strictly from memory (`10 MB`, max `50` pages, `spring.servlet.multipart.file-size-threshold=11MB`, UTF-16-safe truncation at `50,000` characters) without ever calling `getOriginalFilename()` or logging parser error messages.

## Consequences
- Compromise or inspection of the H2 database reveals usage metrics only, never sensitive content or document names.
- Zero-Plaintext and Zero-Filename guarantees are continuously verified by `ZeroPlaintextAuditIntegrationTest` and `DemoProfileIntegrationTest`.
- Active sessions are intentionally lost on application restart, matching the local-first ephemeral trust model.
