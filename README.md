# SafeAIProxy

**Deutsch** | [English](README.en.md)

**Local-First Datenschutz- & Anonymisierungs-Gateway für Cloud-KIs** — entwickelt mit **Java 21 LTS** und **Spring Boot 3.5.16**.

SafeAIProxy erkennt personenbezogene und vertrauliche Entitäten lokal in zwei Stufen (deterministische Java-Detektoren + optionales lokales Ollama-LLM bzw. GPU-freier `demo`-Mock), ermöglicht eine Human-in-the-Loop-Prüfung, pseudonymisiert konsistent mit Platzhaltern wie `[PERSON_1]` und re-hydriert Antworten der Cloud-KI lokal im Arbeitsspeicher. Klartext, Mappings und PDF-Dateinamen verlassen niemals den RAM.

---

## Inhaltsverzeichnis

- [Quickstart im Zero-Setup-`demo`-Modus](#quickstart-im-zero-setup-demo-modus)
- [Lokaler Produktivbetrieb mit Ollama](#lokaler-produktivbetrieb-mit-ollama)
- [Architektur & Datenfluss](#architektur--datenfluss)
- [Fach- & Sicherheitsmerkmale](#fach---sicherheitsmerkmale)
- [Verifizierte Qualitäts- & Eval-Kennzahlen](#verifizierte-qualitäts---eval-kennzahlen)
- [Architecture Decision Records (ADRs)](#architecture-decision-records-adrs)
- [Lizenz](#lizenz)

---

## Quickstart im Zero-Setup-`demo`-Modus

Das `demo`-Profil benötigt **kein Docker**, **keine GPU** und **kein laufendes Ollama**. Es aktiviert einen deterministischen Mock-LLM-Detektor, eine In-Memory-H2-Datenbank und lädt beim Start automatisch synthetische Zero-Plaintext-Beispieldaten (`DemoAuditDataSeeder`, `safeaiproxy.audit.demo-seed=true`), sodass das Dashboard `/dashboard` direkt mit aussagekräftigen Diagrammen und Filtern vorbefüllt ist.

```bash
./gradlew bootRun --args='--spring.profiles.active=demo'
```

Alternativ als ausführbares JAR bauen und starten:

```bash
./gradlew bootJar --no-daemon
java -jar build/libs/safe-ai-proxy-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo
```

Anschließend im Browser öffnen:

- `http://localhost:8080/` — Anonymisierungs-Workbench (Text- & PDF-Analyse, Review, Pseudonymisierung, Re-Hydration)
- `http://localhost:8080/dashboard` — Zero-Plaintext Metrik-Dashboard (Read-Only, vorbefüllt im `demo`-Profil)
- `http://localhost:8080/eval` — Integrierte Evaluations-Suite (*Java-only* vs. *Hybrid*)

---

## Lokaler Produktivbetrieb mit Ollama

Für echte kontextuelle Erkennung (`PERSON`, `ORGANIZATION`, `LOCATION`) wird eine lokale [Ollama](https://ollama.com)-Instanz angebunden. Ist Ollama nicht erreichbar oder deaktiviert, greift automatisch eine **Graceful Degradation** auf rein deterministische Java-Erkennung samt deutschem Hinweisbanner.

```bash
ollama pull qwen2.5:7b
./gradlew bootRun
```

Im Default-Profil persistiert das Zero-Plaintext-Audit-Log ausschließlich Metadaten in einer lokalen H2-Datei (`./data/safeaiproxy-audit`). Die H2-Web-Console ist in allen Profilen deaktiviert.

| Property | Default | Bedeutung |
| --- | --- | --- |
| `safeaiproxy.ollama.base-url` | `http://localhost:11434` | Basis-URL der lokalen Ollama-API (`POST /api/chat`) |
| `safeaiproxy.ollama.model` | `qwen2.5:7b` | Konfiguriertes Ollama-Modell |
| `safeaiproxy.ollama.connect-timeout` | `2s` | HTTP-Verbindungs-Timeout |
| `safeaiproxy.ollama.read-timeout` | `30s` | HTTP-Lese-Timeout |
| `safeaiproxy.ollama.enabled` | `true` | LLM-Erkennung aktivieren/deaktivieren |
| `safeaiproxy.session.ttl` | `30m` | Sliding-TTL für flüchtige RAM-Sitzungen |
| `safeaiproxy.session.max-sessions` | `500` | OOM-Kapazitätsgrenze (Älteste-zuerst-Eviction) |
| `safeaiproxy.audit.demo-seed` | `false` (`true` in `demo`) | Synthetische Beispieldaten beim Start anlegen |
| `spring.servlet.multipart.max-file-size` | `10MB` | Maximale PDF-Upload-Größe |
| `spring.servlet.multipart.file-size-threshold` | `11MB` | Erzwingt reine In-Memory-Verarbeitung ohne Temp-Datei |

---

## Architektur & Datenfluss

Das Projekt folgt einer strikten **Onion-Architektur** (`de.safeaiproxy`: `domain` -> `application` -> `infrastructure` / `web`), abgesichert durch ArchUnit (`ArchitectureTest`). Klartext, Mappings und PDF-Bytes überschreiten niemals die RAM-Grenze.

```mermaid
flowchart LR
    subgraph UI["Lokal: Browser und SSR-Webschicht (web)"]
        USER["Nutzer (Text / PDF / KI-Antwort)"]
        WEB["Spring MVC und Thymeleaf (Bootstrap 5 WebJar)"]
    end

    subgraph APP["Kern: Reine Java-21-Schichten (application + domain)"]
        UC["Use Cases (Analyze, Review, Rehydrate, Eval)"]
        DET["6 Java-Detektoren und SpanMerger (4 Stufen)"]
        ENG["Pseudonymizer und Single-Pass-Rehydrator"]
    end

    subgraph RAM["Strikte RAM-only-Zone (infrastructure)"]
        PDF["PdfBoxTextExtractor (In-Memory, max 10 MB / 50 Seiten)"]
        STORE["InMemorySessionStore (TTL 30m, Cap 500)"]
        LLM["OllamaLlmEntityDetector oder Demo-Mock"]
    end

    subgraph DB["Persistent: Zero-Plaintext-Zone"]
        H2["H2 / Flyway / JDBC (nur Metadaten, 0 Klartext / Dateinamen)"]
    end

    subgraph EXT["Externe Vertrauensgrenze"]
        CLOUD["Cloud-KI (Copy/Paste, nur Platzhalter wie TYPE_N)"]
    end

    USER --> WEB
    WEB --> UC
    UC --> PDF
    UC --> DET
    UC --> LLM
    UC --> ENG
    UC --> STORE
    UC -. "aggregierte Zaehler" .-> H2
    WEB -- "nur pseudonymisiert" --> CLOUD
    CLOUD -- "Antwort mit Platzhaltern" --> WEB
```

---

## Fach- & Sicherheitsmerkmale

- **3 Policy-Profile:** *DSGVO-Standard* (8 Typen, Default), *Gesundheitsdaten / Kundenservice* (alle 9 Typen inkl. `INSURANCE_ID`) und *Dev / Logs* (6 Typen ohne `ORGANIZATION`, `LOCATION`, `INSURANCE_ID`).
- **9 `EntityType`-Kategorien:** `PERSON`, `ORGANIZATION`, `LOCATION`, `EMAIL`, `IBAN`, `PHONE`, `IP_ADDRESS`, `SECRET`, `INSURANCE_ID`.
- **6 deterministische Java-Detektoren:** E-Mail, IBAN (ISO-Längentabelle + Mod-97), Telefonnummer, IPv4/IPv6 (inkl. IPv4-mapped IPv6), Secrets (Provider-Tokens/JWT/PEM/Bearer/Key-Value) und Krankenversicherungsnummer (`INSURANCE_ID`, Mod-10 + Kontextfenster).
- **Deterministischer `SpanMerger` (4-Stufen-Tie-Breaker):** Bei Überlappungen gewinnt streng deterministisch: (1) Quelle `MANUAL > DETERMINISTIC > LLM`, (2) größere Länge, (3) früherer `start`-Index, (4) kleineres `EntityType.ordinal()`.
- **Kollisionsschutz & Single-Pass-Re-Hydration:** Typ-bewusste Normalisierung (`SECRET` strikt case-sensitive), Reservierung literaler `[TYPE_N]`-Tokens im Eingabetext, Multi-Turn-Konsistenz innerhalb einer Sitzung sowie genau ein linearer, nicht-rekursiver Re-Hydrations-Pass inkl. Warnhinweis bei halluzinierten Platzhaltern (z. B. `[PERSON_99]`).
- **In-Memory-PDF-Upload (Apache PDFBox 3.0.8):** Max. `10 MB`, max. `50` Seiten, UTF-16-surrogate-sichere Kürzung auf `50.000` Zeichen mit Warnbanner; `getOriginalFilename()` und Parser-Fehlermeldungen werden weder gespeichert noch geloggt.
- **Zero-Plaintext-Audit-Log & Dashboard (`/dashboard`):** H2 + Flyway + Spring Data JDBC speichern ausschließlich Metadaten (`policy_profile`, `detection_mode`, `source_type` `TEXT`/`PDF`, Zeichen-/Entitäten-/Edits-Zähler, Laufzeit); Read-Only-Dashboard mit toleranten GET-Filtern.
- **Strikte UI- & XSS-Hygiene:** Reines SSR-Thymeleaf mit lokalem Bootstrap `5.3.8` WebJar (`0 th:utext`, `0` Inline-JS, `0` Inline-CSS, `0` CDN), automatisiert geprüft durch `TemplateHygieneTest`.
- **Sofort-Löschung:** Der Button *„Sitzung sofort löschen“* entfernt Text und Mapping unverzüglich aus dem RAM; Folgezugriffe werden sauber mit einem deutschen Hinweisbanner abgewiesen.

---

## Verifizierte Qualitäts- & Eval-Kennzahlen

Alle Kennzahlen stammen aus dem reproduzierbaren CI-/Build-Lauf (`./gradlew check --rerun-tasks bootJar --no-daemon` sowie `SPRING_PROFILES_ACTIVE=demo ./gradlew test --rerun-tasks --no-daemon`):

- **Automatisierte Tests:** **166** JUnit-Tests grün (`0` Fehler, `0` übersprungen — Default- & `demo`-Profil, inkl. `ArchitectureTest`, `TemplateHygieneTest`, `DocumentationHygieneTest`, `ZeroPlaintextAuditIntegrationTest` & `DemoProfileIntegrationTest`)
- **Domänen-Testabdeckung (JaCoCo LINE):** **95,88 %** (`651/679` Zeilen, Pflicht-Gate `>= 85 %` an `./gradlew check` gebunden)
- **GitHub Actions CI:** Beide Profile (Default + `demo`) sowie `bootJar` sind in [`.github/workflows/ci.yml`](.github/workflows/ci.yml) abgesichert

### Integrierte Eval-Suite — Synthetischer `demo`-Profil-Benchmark

> **Wichtiger Transparenzhinweis:** Die folgenden Werte sind ein **synthetischer `demo`-Profil-Benchmark** mit dem deterministischen `DemoLlmEntityDetector`-Mock auf `11` rein synthetischen, PII-freien Szenarien (`42` Ground-Truth-Spans in `src/main/resources/eval/synthetic-eval-dataset.json`). Es handelt sich **ausdrücklich nicht um ein reales LLM-Benchmark** mit Ollama. Die Eval-Suite erzeugt `0` Einträge in `audit_log`.

**Profil `HEALTHCARE_CUSTOMER_SERVICE` (alle 9 `EntityType`s, `42` Ground-Truth-Spans):**

| Metrik | Java-only | Hybrid (`demo`-Mock) | Delta |
| --- | ---: | ---: | ---: |
| Strict Exact Match — Micro-Precision | 92,3 % | 95,0 % | +2,7 Pp |
| Strict Exact Match — Micro-Recall | 57,1 % | 90,5 % | +33,3 Pp |
| Strict Exact Match — Micro-F1 | 70,6 % | 92,7 % | +22,1 Pp |
| Strict Exact Match — Macro-F1 | 61,1 % | 92,2 % | +31,1 Pp |
| 1:1 Overlap-Match — Micro-Precision | 100,0 % | 100,0 % | 0,0 Pp |
| 1:1 Overlap-Match — Micro-Recall | 61,9 % | 95,2 % | +33,3 Pp |
| 1:1 Overlap-Match — Micro-F1 | 76,5 % | 97,6 % | +21,1 Pp |
| 1:1 Overlap-Match — Macro-F1 | 66,7 % | 97,8 % | +31,1 Pp |

**Einordnung der weiteren Profile & Anti-Overfitting:**

- `GDPR_STANDARD` (`39` Spans, 8 Typen ohne `INSURANCE_ID`): Strict Micro-F1 steigt im synthetischen `demo`-Mock von 67,7 % auf 92,1 % (+24,4 Pp).
- `DEV_LOGS` (`29` Spans, 6 Typen ohne `ORGANIZATION`, `LOCATION`, `INSURANCE_ID`): Strict Micro-F1 steigt von 80,8 % auf 91,2 % (+10,5 Pp).
- **2 bewusste Anti-Overfitting-Kontextfälle:** Die Szenarien `eval-10` (Personenname ohne Anrede) und `eval-11` (Organisationsname ohne Rechtsform-Suffix) werden vom Regex-basierten `demo`-Mock bewusst nicht erkannt, sodass der Recall realistisch unter `100 %` bleibt. Bei einem Mid-Run-Ausfall eines echten Ollama-Servers setzt `RunEvaluationUseCase` das Hybrid-Ergebnis vollständig auf `Java-only` zurück und bricht verbleibende LLM-Aufrufe ab.

---

## Architecture Decision Records (ADRs)

- [ADR 001 — Onion Architecture for SafeAIProxy](docs/adr/001-onion-architecture.md)
- [ADR 002 — Hybrid Detection and Deterministic SpanMerger](docs/adr/002-hybrid-detection-and-deterministic-span-merger.md)
- [ADR 003 — RAM-Only Sessions and Zero-Plaintext Audit Log](docs/adr/003-ram-only-sessions-and-zero-plaintext-audit-log.md)
- [ADR 004 — Server-Side Thymeleaf and Zero-Setup Demo Mode](docs/adr/004-server-side-thymeleaf-and-zero-setup-demo-mode.md)

---

## Lizenz

Dieses Projekt steht unter der [MIT-Lizenz](LICENSE).
