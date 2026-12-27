package de.safeaiproxy.application;

import de.safeaiproxy.domain.TextSpan;

import java.util.List;
import java.util.Objects;

/**
 * Result returned by an {@link LlmEntityDetector} invocation, including mode and degradation state.
 *
 * @param spans detected entity spans (defensively copied, unmodifiable)
 * @param mode resulting detection mode
 * @param degraded {@code true} if the LLM backend was unavailable or failed and detection degraded
 */
public record LlmDetectionResult(
		List<TextSpan> spans,
		DetectionMode mode,
		boolean degraded
) {
	public LlmDetectionResult {
		spans = spans == null ? List.of() : List.copyOf(spans);
		Objects.requireNonNull(mode, "mode must not be null");
	}

	/**
	 * Creates a successful hybrid detection result from a real LLM backend.
	 *
	 * @param spans detected spans
	 * @return hybrid detection result
	 */
	public static LlmDetectionResult hybrid(List<TextSpan> spans) {
		return new LlmDetectionResult(spans, DetectionMode.HYBRID, false);
	}

	/**
	 * Creates a successful detection result from the deterministic demo mock detector.
	 *
	 * @param spans detected spans
	 * @return demo detection result
	 */
	public static LlmDetectionResult demo(List<TextSpan> spans) {
		return new LlmDetectionResult(spans, DetectionMode.DEMO, false);
	}

	/**
	 * Creates a degraded fallback result indicating that the LLM backend was unreachable or failed.
	 *
	 * @return degraded deterministic result
	 */
	public static LlmDetectionResult degradedFallback() {
		return new LlmDetectionResult(List.of(), DetectionMode.DETERMINISTIC, true);
	}

	/**
	 * Creates a result indicating that LLM detection is intentionally disabled by configuration.
	 *
	 * @return non-degraded deterministic result
	 */
	public static LlmDetectionResult disabled() {
		return new LlmDetectionResult(List.of(), DetectionMode.DETERMINISTIC, false);
	}
}
