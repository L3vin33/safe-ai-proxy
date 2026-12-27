package de.safeaiproxy.infrastructure.llm;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministically maps text fragments returned by an LLM onto exact {@link TextSpan} offsets
 * using Unicode word-boundary checks.
 */
public final class LlmTextSpanMatcher {

	private static final int MIN_FRAGMENT_LENGTH = 2;

	/**
	 * Finds all non-overlapping occurrences of {@code fragment} (trimmed) in {@code text}
	 * respecting Unicode word boundaries.
	 *
	 * @param text full input text
	 * @param fragment entity text returned by the LLM
	 * @param entityType assigned entity type
	 * @return list of valid {@link DetectionSource#LLM} spans (empty if invalid or unmatched)
	 */
	public List<TextSpan> findAllMatches(String text, String fragment, EntityType entityType) {
		if (text == null || text.isEmpty() || fragment == null || entityType == null) {
			return List.of();
		}
		String trimmed = fragment.trim();
		if (trimmed.length() < MIN_FRAGMENT_LENGTH) {
			return List.of();
		}

		boolean checkStartBoundary = Character.isLetterOrDigit(trimmed.codePointAt(0));
		boolean checkEndBoundary = Character.isLetterOrDigit(trimmed.codePointBefore(trimmed.length()));

		List<TextSpan> matches = new ArrayList<>();
		int searchFrom = 0;
		while (searchFrom <= text.length() - trimmed.length()) {
			int start = text.indexOf(trimmed, searchFrom);
			if (start < 0) {
				break;
			}
			int end = start + trimmed.length();
			if (hasValidBoundaries(text, start, end, checkStartBoundary, checkEndBoundary)) {
				matches.add(new TextSpan(start, end, entityType, DetectionSource.LLM));
				searchFrom = end;
			} else {
				searchFrom = start + 1;
			}
		}
		return List.copyOf(matches);
	}

	private static boolean hasValidBoundaries(
			String text,
			int start,
			int end,
			boolean checkStartBoundary,
			boolean checkEndBoundary
	) {
		if (checkStartBoundary && start > 0 && Character.isLetterOrDigit(text.codePointBefore(start))) {
			return false;
		}
		if (checkEndBoundary && end < text.length() && Character.isLetterOrDigit(text.codePointAt(end))) {
			return false;
		}
		return true;
	}
}
