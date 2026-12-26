package de.safeaiproxy.domain.evaluation;

import de.safeaiproxy.domain.EntityType;

import java.util.Objects;

/**
 * Per-entity-type evaluation metrics.
 *
 * @param entityType evaluated entity type (non-null)
 * @param truePositives count of matched spans ({@code >= 0})
 * @param falsePositives count of unmatched predicted spans ({@code >= 0})
 * @param falseNegatives count of unmatched ground-truth spans ({@code >= 0})
 * @param precision {@code TP / (TP + FP)}, or {@code 0.0} when denominator is {@code 0}
 * @param recall {@code TP / (TP + FN)}, or {@code 0.0} when denominator is {@code 0}
 * @param f1 {@code 2 * P * R / (P + R)}, or {@code 0.0} when denominator is {@code 0}
 */
public record EntityTypeMetrics(
		EntityType entityType,
		int truePositives,
		int falsePositives,
		int falseNegatives,
		double precision,
		double recall,
		double f1
) {
	/**
	 * Validates non-null entity type and non-negative counts.
	 */
	public EntityTypeMetrics {
		Objects.requireNonNull(entityType, "entityType must not be null");
		if (truePositives < 0 || falsePositives < 0 || falseNegatives < 0) {
			throw new IllegalArgumentException("Metric counts must be >= 0");
		}
	}
}
