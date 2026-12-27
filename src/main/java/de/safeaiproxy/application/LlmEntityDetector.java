package de.safeaiproxy.application;

import de.safeaiproxy.domain.PolicyProfile;

/**
 * Outbound port for secondary LLM-based entity detection (Ollama or deterministic demo mock).
 */
public interface LlmEntityDetector {

	/**
	 * Detects additional entity spans in {@code text} respecting {@code policyProfile}.
	 * Implementations should return {@link LlmDetectionResult#degradedFallback()} instead of throwing
	 * when the underlying LLM service is unavailable.
	 *
	 * @param text input text to analyze
	 * @param policyProfile active policy profile controlling enabled types and thresholds
	 * @return detection result with spans, mode, and degradation state
	 */
	LlmDetectionResult detect(String text, PolicyProfile policyProfile);
}
