# SafeAIProxy

[Deutsch](README.md) | **English**

**Local-First Privacy & Anonymization Gateway for Cloud AIs** — built with **Java 21 LTS** and **Spring Boot 3.5.16**.

SafeAIProxy detects personally identifiable and confidential entities locally in two stages (deterministic Java detectors + optional local Ollama LLM or GPU-free `demo` mock), provides human-in-the-loop review, pseudonymizes consistently with placeholders like `[PERSON_1]`, and re-hydrates cloud AI responses locally in memory. Plaintext, mappings, and PDF filenames never leave RAM.

---

## Table of Contents

- [Zero-Setup Quickstart (`demo` Profile)](#zero-setup-quickstart-demo-profile)
- [Local Production Setup with Ollama](#local-production-setup-with-ollama)
- [Architecture & Data Flow](#architecture--data-flow)
- [Core Functional & Security Highlights](#core-functional--security-highlights)
- [Verified Quality & Evaluation Metrics](#verified-quality--evaluation-metrics)
- [Architecture Decision Records (ADRs)](#architecture-decision-records-adrs)
- [License](#license)

---

## Zero-Setup Quickstart (`demo` Profile)

The `demo` profile requires **no Docker**, **no GPU**, and **no running Ollama instance**. It activates a deterministic mock LLM detector, an in-memory H2 database, and automatically seeds synthetic zero-plaintext sample entries on startup (`DemoAuditDataSeeder`, `safeaiproxy.audit.demo-seed=true`), so `/dashboard` is immediately populated with charts and working filters.

```bash
./gradlew bootRun --args='--spring.profiles.active=demo'
```

Alternatively, build and run the executable JAR:

```bash
./gradlew bootJar --no-daemon
java -jar build/libs/safe-ai-proxy-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo
```

Open in your browser:

- `http://localhost:8080/` — Anonymization Workbench (text & PDF analysis, review, pseudonymization, re-hydration)
- `http://localhost:8080/dashboard` — Zero-Plaintext Metrics Dashboard (read-only, pre-populated in `demo` profile)
- `http://localhost:8080/eval` — Built-in Evaluation Suite (*Java-only* vs. *Hybrid*)

---

## Local Production Setup with Ollama

For real contextual entity detection (`PERSON`, `ORGANIZATION`, `LOCATION`), connect a local [Ollama](https://ollama.com) instance. Whenever Ollama is unreachable or disabled, SafeAIProxy **gracefully degrades** to deterministic Java detection and displays a clear status banner in the UI.

```bash
ollama pull qwen2.5:7b
./gradlew bootRun
```

In the default profile, the zero-plaintext audit log persists metadata only to a local H2 file (`./data/safeaiproxy-audit`). The H2 web console remains disabled across all profiles.

| Property | Default | Description |
| --- | --- | --- |
| `safeaiproxy.ollama.base-url` | `http://localhost:11434` | Base URL of the local Ollama API (`POST /api/chat`) |
| `safeaiproxy.ollama.model` | `qwen2.5:7b` | Configured Ollama model tag |
| `safeaiproxy.ollama.connect-timeout` | `2s` | HTTP connect timeout |
| `safeaiproxy.ollama.read-timeout` | `30s` | HTTP read timeout |
| `safeaiproxy.ollama.enabled` | `true` | Enable or disable LLM detection |
| `safeaiproxy.session.ttl` | `30m` | Sliding TTL for volatile RAM sessions |
| `safeaiproxy.session.max-sessions` | `500` | OOM capacity cap (oldest-first eviction) |
| `safeaiproxy.audit.demo-seed` | `false` (`true` in `demo`) | Seed synthetic metadata on startup |
| `spring.servlet.multipart.max-file-size` | `10MB` | Maximum PDF upload size |
| `spring.servlet.multipart.file-size-threshold` | `11MB` | Keeps multipart uploads strictly in memory |

---

## Architecture & Data Flow

The codebase enforces a strict **Onion Architecture** (`de.safeaiproxy`: `domain` -> `application` -> `infrastructure` / `web`) verified by ArchUnit (`ArchitectureTest`). Plaintext, mappings, and PDF bytes never leave the RAM boundary.

```mermaid
flowchart LR
    subgraph UI["Local: Browser and SSR Web Layer (web)"]
        USER["User (Text / PDF / AI Response)"]
        WEB["Spring MVC and Thymeleaf (Bootstrap 5 WebJar)"]
    end

    subgraph APP["Core: Pure Java 21 Layers (application + domain)"]
        UC["Use Cases (Analyze, Review, Rehydrate, Eval)"]
        DET["6 Java Detectors and SpanMerger (4 Levels)"]
        ENG["Pseudonymizer and Single-Pass Rehydrator"]
    end

    subgraph RAM["Strict RAM-Only Zone (infrastructure)"]
        PDF["PdfBoxTextExtractor (In-Memory, max 10 MB / 50 pages)"]
        STORE["InMemorySessionStore (TTL 30m, Cap 500)"]
        LLM["OllamaLlmEntityDetector or Demo Mock"]
    end

    subgraph DB["Persistent: Zero-Plaintext Zone"]
        H2["H2 / Flyway / JDBC (metadata only, 0 plaintext / filenames)"]
    end

    subgraph EXT["External Trust Boundary"]
        CLOUD["Cloud AI (Copy/Paste, placeholders like TYPE_N only)"]
    end

    USER --> WEB
    WEB --> UC
    UC --> PDF
    UC --> DET
    UC --> LLM
    UC --> ENG
    UC --> STORE
    UC -. "aggregated counts" .-> H2
    WEB -- "pseudonymized only" --> CLOUD
    CLOUD -- "response with placeholders" --> WEB
```

---

## Core Functional & Security Highlights

- **3 Policy Profiles:** *GDPR Standard* (8 types, default), *Healthcare / Customer Service* (all 9 types including `INSURANCE_ID`), and *Dev / Logs* (6 types excluding `ORGANIZATION`, `LOCATION`, `INSURANCE_ID`).
- **9 `EntityType` Values:** `PERSON`, `ORGANIZATION`, `LOCATION`, `EMAIL`, `IBAN`, `PHONE`, `IP_ADDRESS`, `SECRET`, `INSURANCE_ID`.
- **6 Deterministic Java Detectors:** Email, IBAN (ISO length table + Mod-97), phone numbers, IPv4/IPv6 (including IPv4-mapped IPv6), secrets (provider tokens/JWT/PEM/Bearer/key-value), and health insurance IDs (`INSURANCE_ID`, Mod-10 + context window).
- **Deterministic `SpanMerger` (4-Level Tie-Breaker):** Overlapping spans are resolved strictly by: (1) source `MANUAL > DETERMINISTIC > LLM`, (2) greater length, (3) earlier `start` index, (4) lower `EntityType.ordinal()`.
- **Collision Protection & Single-Pass Re-Hydration:** Type-aware normalization (`SECRET` strictly case-sensitive), reservation of literal `[TYPE_N]` tokens in source text, multi-turn session consistency, and a single linear non-recursive re-hydration pass with warning alerts for hallucinated placeholders (e.g., `[PERSON_99]`).
- **In-Memory PDF Upload (Apache PDFBox 3.0.8):** Max `10 MB`, max `50` pages, UTF-16-surrogate-safe truncation at `50,000` characters with warning banner; `getOriginalFilename()` and parser error messages are never stored or logged.
- **Zero-Plaintext Audit Log & Dashboard (`/dashboard`):** H2 + Flyway + Spring Data JDBC persist metadata only (`policy_profile`, `detection_mode`, `source_type` `TEXT`/`PDF`, char/entity/edit counts, duration); read-only dashboard with tolerant GET filters.
- **Strict UI & XSS Hygiene:** Pure SSR Thymeleaf with local Bootstrap `5.3.8` WebJar (`0 th:utext`, `0` inline JS, `0` inline CSS, `0` CDN), enforced automatically by `TemplateHygieneTest`.
- **Immediate Wipe:** Clicking immediate session deletion removes text and mappings from RAM at once; subsequent stale requests are cleanly rejected with a user-facing warning banner.

---

## Verified Quality & Evaluation Metrics

All metrics below come from reproducible clean builds (`./gradlew check --rerun-tasks bootJar --no-daemon` and `SPRING_PROFILES_ACTIVE=demo ./gradlew test --rerun-tasks --no-daemon`):

- **Automated Tests:** **166** JUnit tests passing (`0` failures, `0` skipped — both default and `demo` profiles, including `ArchitectureTest`, `TemplateHygieneTest`, `DocumentationHygieneTest`, `ZeroPlaintextAuditIntegrationTest`, and `DemoProfileIntegrationTest`)
- **Domain Line Coverage (JaCoCo LINE):** **95.88%** (`651/679` lines, enforced `>= 85%` gate on `./gradlew check`)
- **GitHub Actions CI:** Both profiles (default + `demo`) and `bootJar` are verified in [`.github/workflows/ci.yml`](.github/workflows/ci.yml)

### Built-In Evaluation Suite — Synthetic `demo`-Profile Benchmark

> **Transparency Notice:** The numbers below represent a **synthetic `demo`-profile benchmark** using the deterministic `DemoLlmEntityDetector` mock across `11` synthetic, PII-free scenarios (`42` ground-truth spans in `src/main/resources/eval/synthetic-eval-dataset.json`). They are **explicitly NOT a real Ollama LLM benchmark**. Running the evaluation suite writes `0` rows to `audit_log`.

**Profile `HEALTHCARE_CUSTOMER_SERVICE` (all 9 `EntityType`s, `42` ground-truth spans):**

| Metric | Java-only | Hybrid (`demo` Mock) | Delta |
| --- | ---: | ---: | ---: |
| Strict Exact Match — Micro-Precision | 92.3% | 95.0% | +2.7 pp |
| Strict Exact Match — Micro-Recall | 57.1% | 90.5% | +33.3 pp |
| Strict Exact Match — Micro-F1 | 70.6% | 92.7% | +22.1 pp |
| Strict Exact Match — Macro-F1 | 61.1% | 92.2% | +31.1 pp |
| 1:1 Overlap-Match — Micro-Precision | 100.0% | 100.0% | 0.0 pp |
| 1:1 Overlap-Match — Micro-Recall | 61.9% | 95.2% | +33.3 pp |
| 1:1 Overlap-Match — Micro-F1 | 76.5% | 97.6% | +21.1 pp |
| 1:1 Overlap-Match — Macro-F1 | 66.7% | 97.8% | +31.1 pp |

**Additional Profiles & Anti-Overfitting Design:**

- `GDPR_STANDARD` (`39` spans, 8 types without `INSURANCE_ID`): Strict Micro-F1 improves in the synthetic `demo` mock from 67.7% to 92.1% (+24.4 pp).
- `DEV_LOGS` (`29` spans, 6 types without `ORGANIZATION`, `LOCATION`, `INSURANCE_ID`): Strict Micro-F1 improves from 80.8% to 91.2% (+10.5 pp).
- **2 intentional anti-overfitting context cases:** Scenarios `eval-10` (person name without salutation) and `eval-11` (organization name without legal suffix) stay undetected by the regex-based `demo` mock so recall remains realistically below `100%`. On any mid-run LLM outage, `RunEvaluationUseCase` resets the entire hybrid span set back to `Java-only` and short-circuits remaining LLM calls.

---

## Architecture Decision Records (ADRs)

- [ADR 001 — Onion Architecture for SafeAIProxy](docs/adr/001-onion-architecture.md)
- [ADR 002 — Hybrid Detection and Deterministic SpanMerger](docs/adr/002-hybrid-detection-and-deterministic-span-merger.md)
- [ADR 003 — RAM-Only Sessions and Zero-Plaintext Audit Log](docs/adr/003-ram-only-sessions-and-zero-plaintext-audit-log.md)
- [ADR 004 — Server-Side Thymeleaf and Zero-Setup Demo Mode](docs/adr/004-server-side-thymeleaf-and-zero-setup-demo-mode.md)

---

## License

This project is licensed under the [MIT License](LICENSE).
