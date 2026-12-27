package de.safeaiproxy.domain.engine;

import java.util.List;
import java.util.Objects;

/**
 * Immutable result of single-pass re-hydration of a cloud AI response.
 *
 * @param rehydratedText response text with known session placeholders replaced
 * @param replacedCount total number of placeholder occurrences replaced
 * @param unknownPlaceholders deduplicated list of unknown valid-{@code EntityType} placeholders
 *                            in order of first appearance
 */
public record RehydrationResult(
		String rehydratedText,
		int replacedCount,
		List<String> unknownPlaceholders
) {
	/**
	 * Validates invariants and creates a defensive unmodifiable copy of {@code unknownPlaceholders}.
	 */
	public RehydrationResult {
		Objects.requireNonNull(rehydratedText, "rehydratedText must not be null");
		if (replacedCount < 0) {
			throw new IllegalArgumentException("replacedCount must be >= 0, got " + replacedCount);
		}
		Objects.requireNonNull(unknownPlaceholders, "unknownPlaceholders must not be null");
		unknownPlaceholders = List.copyOf(unknownPlaceholders);
	}

	/**
	 * Formats strictly non-sensitive metadata to prevent accidental plaintext or placeholder leaks.
	 *
	 * @return metadata-only string representation
	 */
	@Override
	public String toString() {
		return "RehydrationResult{"
				+ "rehydratedLength=" + rehydratedText.length()
				+ ", replacedCount=" + replacedCount
				+ ", unknownPlaceholderCount=" + unknownPlaceholders.size()
				+ '}';
	}
}
