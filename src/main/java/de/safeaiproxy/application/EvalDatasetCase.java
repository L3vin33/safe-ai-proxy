package de.safeaiproxy.application;

import de.safeaiproxy.domain.TextSpan;

import java.util.List;
import java.util.Objects;

/**
 * Single synthetic evaluation scenario with ground-truth spans.
 * {@link #toString()} intentionally omits raw scenario text.
 *
 * @param id stable scenario identifier
 * @param title concise German scenario title
 * @param text synthetic, PII-free input text
 * @param groundTruthSpans expected entity spans relative to {@code text}
 */
public record EvalDatasetCase(
		String id,
		String title,
		String text,
		List<TextSpan> groundTruthSpans
) {
	public EvalDatasetCase {
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("id must not be blank");
		}
		if (title == null || title.isBlank()) {
			throw new IllegalArgumentException("title must not be blank");
		}
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("text must not be blank");
		}
		Objects.requireNonNull(groundTruthSpans, "groundTruthSpans must not be null");
		for (TextSpan span : groundTruthSpans) {
			Objects.requireNonNull(span, "groundTruthSpans must not contain null elements");
			if (span.start() < 0 || span.end() > text.length()) {
				throw new IllegalArgumentException("Span bounds out of range for case " + id);
			}
		}
		groundTruthSpans = List.copyOf(groundTruthSpans);
	}

	@Override
	public String toString() {
		return "EvalDatasetCase{id='" + id + "', title='" + title
				+ "', textLength=" + text.length()
				+ ", groundTruthSpanCount=" + groundTruthSpans.size() + '}';
	}
}
