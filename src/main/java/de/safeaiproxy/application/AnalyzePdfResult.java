package de.safeaiproxy.application;

import java.util.Objects;

/**
 * Result of analyzing an uploaded PDF in memory.
 * {@link #toString()} intentionally exposes metadata only.
 *
 * @param session stored RAM session created by the detection pipeline
 * @param textTruncated {@code true} if extracted text exceeded {@link AnalyzePdfUseCase#MAX_TEXT_LENGTH}
 */
public record AnalyzePdfResult(ProxySession session, boolean textTruncated) {

	public AnalyzePdfResult {
		Objects.requireNonNull(session, "session must not be null");
	}

	@Override
	public String toString() {
		return "AnalyzePdfResult{session=" + session + ", textTruncated=" + textTruncated + '}';
	}
}
