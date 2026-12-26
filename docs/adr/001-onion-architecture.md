# ADR 001: Onion Architecture for SafeAIProxy

- **Status:** Accepted
- **Date:** 2026-12-26

## Context
SafeAIProxy combines deterministic PII detection, optional local LLM inference (Ollama or a GPU-free `demo` mock), RAM-only pseudonymization/re-hydration, a zero-plaintext H2 audit log, and PDF extraction. Coupling core privacy logic to Spring, HTTP clients, or database adapters would make deterministic testing and privacy guarantees fragile.

## Decision
Structure `de.safeaiproxy` strictly as an **Onion Architecture** (`domain` -> `application` -> `infrastructure` / `web`):
- `domain`: Pure Java 21 (detectors, `SpanMerger`, `Pseudonymizer`, `Rehydrator`, `EvaluationCalculator`); zero Spring, Jakarta, SQL, Web, or PDFBox imports.
- `application`: Use cases and outbound port interfaces depending only on `domain`.
- `infrastructure`: Replaceable adapters (Ollama client, `demo` mock, RAM TTL session store, H2/Flyway JDBC audit log, PDFBox extractor).
- `web`: Spring MVC controllers and Thymeleaf views; never depends directly on `infrastructure`.

## Consequences
- `ArchitectureTest` (ArchUnit) enforces layer boundaries in CI; JaCoCo enforces `>= 85 %` line coverage on `domain` from Phase 1 onward.
- Deterministic domain tests execute in milliseconds without starting a Spring context or requiring a GPU.
