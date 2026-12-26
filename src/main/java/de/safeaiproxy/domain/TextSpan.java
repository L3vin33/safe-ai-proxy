package de.safeaiproxy.domain;

import java.util.Objects;

/**
 * Immutable half-open text span {@code [start, end)} representing a detected entity.
 *
 * @param start inclusive start character index ({@code >= 0})
 * @param end exclusive end character index ({@code > start})
 * @param entityType detected entity type (non-null)
 * @param source origin of the detection (non-null)
 */
public record TextSpan(int start, int end, EntityType entityType, DetectionSource source) {

	/**
	 * Validates span bounds and non-null metadata invariants.
	 *
	 * @throws IllegalArgumentException if {@code start < 0} or {@code end <= start}
	 * @throws NullPointerException if {@code entityType} or {@code source} is {@code null}
	 */
	public TextSpan {
		if (start < 0) {
			throw new IllegalArgumentException("Span start must be >= 0, got " + start);
		}
		if (end <= start) {
			throw new IllegalArgumentException(
					"Span end (" + end + ") must be strictly greater than start (" + start + ")"
			);
		}
		Objects.requireNonNull(entityType, "entityType must not be null");
		Objects.requireNonNull(source, "source must not be null");
	}

	/**
	 * Returns the character length of this span ({@code end - start}).
	 *
	 * @return positive span length
	 */
	public int length() {
		return end - start;
	}

	/**
	 * Checks whether this half-open span overlaps with {@code other}.
	 * Adjacent spans (e.g. {@code [0, 5)} and {@code [5, 10)}) do not overlap.
	 *
	 * @param other span to compare against (non-null)
	 * @return {@code true} if the spans share at least one character position
	 * @throws NullPointerException if {@code other} is {@code null}
	 */
	public boolean overlaps(TextSpan other) {
		Objects.requireNonNull(other, "other must not be null");
		return this.start < other.end && other.start < this.end;
	}

	/**
	 * Extracts the substring covered by this span from {@code text}.
	 *
	 * @param text source text (non-null, length {@code >= end})
	 * @return exact slice {@code text.substring(start, end)}
	 * @throws NullPointerException if {@code text} is {@code null}
	 * @throws IllegalArgumentException if {@code end > text.length()}
	 */
	public String extractFrom(String text) {
		Objects.requireNonNull(text, "text must not be null");
		if (end > text.length()) {
			throw new IllegalArgumentException(
					"Span end (" + end + ") exceeds text length (" + text.length() + ")"
			);
		}
		return text.substring(start, end);
	}
}
