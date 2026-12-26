package de.safeaiproxy.domain.evaluation;

import java.util.Objects;

/**
 * Complete evaluation report containing Strict Exact Match and 1:1 Overlap Match metrics.
 *
 * @param strictExactMatch exact match on {@code (start, end, entityType)} ignoring source
 * @param overlapMatch strict 1:1 overlapping match on same {@code entityType}
 */
public record EvaluationReport(
		EvaluationMetrics strictExactMatch,
		EvaluationMetrics overlapMatch
) {
	/**
	 * Validates both metric sets are non-null.
	 */
	public EvaluationReport {
		Objects.requireNonNull(strictExactMatch, "strictExactMatch must not be null");
		Objects.requireNonNull(overlapMatch, "overlapMatch must not be null");
	}
}
