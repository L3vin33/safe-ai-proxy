# ADR 002: Hybrid Detection and Deterministic SpanMerger

- **Status:** Accepted
- **Date:** 2026-12-27

## Context
Structured entities such as e-mail addresses, IBANs, phone numbers, IP addresses, API secrets, and health insurance IDs (`INSURANCE_ID`) are detected reliably and fast by deterministic rules. Unstructured contextual entities (`PERSON`, `ORGANIZATION`, `LOCATION`) benefit from a local LLM, but LLM availability and output boundaries cannot be guaranteed across developer machines or CI runners.

## Decision
Combine a two-stage detection pipeline with a strictly deterministic merger:
- **Stage 1 (Deterministic):** `DeterministicDetectionPipeline` runs six pure-Java detectors (`EmailDetector`, `IbanDetector`, `PhoneDetector`, `IpAddressDetector`, `SecretDetector`, `InsuranceIdDetector`) filtered by the active `PolicyProfile`.
- **Stage 2 (Optional Local LLM):** `OllamaLlmEntityDetector` calls a local Ollama instance (`POST /api/chat`, default `qwen2.5:7b`, configurable URL, timeouts, and per-profile `minLlmConfidence()` thresholds). Under `@Profile("demo")`, `DemoLlmEntityDetector` provides a deterministic, GPU-free mock for demos and CI.
- **Graceful Degradation:** When Ollama is disabled, unreachable, or fails, detection degrades to `DetectionMode.DETERMINISTIC` with a clear German fallback banner. In `RunEvaluationUseCase`, any mid-run degradation resets the entire hybrid span set to deterministic results and short-circuits remaining LLM calls so degraded runs never mix partial LLM output.
- **4-Level Tie-Breaker (`SpanMerger`):** Overlapping spans are resolved deterministically to an overlap-free, start-sorted list by: (1) source (`MANUAL > DETERMINISTIC > LLM`), (2) span length (`end - start` descending), (3) earliest `start` index, and (4) lowest `EntityType.ordinal()`.

## Consequences
- Structured PII remains protected even without a running LLM or GPU.
- Manual user corrections always override automated detections predictably.
- Evaluation runs remain internally consistent during mid-run LLM outages.
