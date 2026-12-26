package de.safeaiproxy.domain.evaluation;

import de.safeaiproxy.domain.EntityType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Aggregated evaluation metrics across all {@link EntityType} values.
 *
 * @param totalTruePositives sum of true positives across all types
 * @param totalFalsePositives sum of false positives across all types
 * @param totalFalseNegatives sum of false negatives across all types
 * @param microPrecision micro-averaged precision ({@code 0.0} if denominator is {@code 0})
 * @param microRecall micro-averaged recall ({@code 0.0} if denominator is {@code 0})
 * @param microF1 micro-averaged F1 ({@code 0.0} if denominator is {@code 0})
 * @param macroF1 arithmetic mean of F1 over active types where {@code TP + FP + FN > 0} ({@code 0.0} if none)
 * @param perType unmodifiable map containing metrics for all 9 {@link EntityType} values
 */
public record EvaluationMetrics(
		int totalTruePositives,
		int totalFalsePositives,
		int totalFalseNegatives,
		double microPrecision,
		double microRecall,
		double microF1,
		double macroF1,
		Map<EntityType, EntityTypeMetrics> perType
) {
	/**
	 * Validates invariants and creates an unmodifiable defensive {@link EnumMap} copy.
	 */
	public EvaluationMetrics {
		Objects.requireNonNull(perType, "perType must not be null");
		EnumMap<EntityType, EntityTypeMetrics> copy = new EnumMap<>(EntityType.class);
		copy.putAll(perType);
		perType = Collections.unmodifiableMap(copy);
	}
}
