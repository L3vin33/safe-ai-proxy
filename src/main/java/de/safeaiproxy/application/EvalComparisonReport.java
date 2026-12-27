package de.safeaiproxy.application;

import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.evaluation.EvaluationReport;

import java.util.Objects;

/**
 * Immutable comparison report contrasting Java-only deterministic detection against Hybrid detection
 * on the same synthetic dataset under a selected {@link PolicyProfile}.
 *
 * @param policyProfile active policy profile used for detection and ground-truth filtering
 * @param hybridDetectionMode detection mode achieved during the hybrid run
 * @param ollamaDegraded {@code true} if the hybrid run fell back via short-circuit due to LLM unavailability
 * @param caseCount number of evaluated dataset cases
 * @param groundTruthSpanCount total number of active ground-truth spans after policy filtering
 * @param javaOnlyDurationMs elapsed wall time for the deterministic run in milliseconds
 * @param hybridDurationMs elapsed wall time for the hybrid run in milliseconds
 * @param javaOnlyReport evaluation report for Java-only detection
 * @param hybridReport evaluation report for Hybrid detection
 */
public record EvalComparisonReport(
		PolicyProfile policyProfile,
		DetectionMode hybridDetectionMode,
		boolean ollamaDegraded,
		int caseCount,
		int groundTruthSpanCount,
		long javaOnlyDurationMs,
		long hybridDurationMs,
		EvaluationReport javaOnlyReport,
		EvaluationReport hybridReport
) {
	public EvalComparisonReport {
		Objects.requireNonNull(policyProfile, "policyProfile must not be null");
		Objects.requireNonNull(hybridDetectionMode, "hybridDetectionMode must not be null");
		Objects.requireNonNull(javaOnlyReport, "javaOnlyReport must not be null");
		Objects.requireNonNull(hybridReport, "hybridReport must not be null");
		if (caseCount < 0 || groundTruthSpanCount < 0 || javaOnlyDurationMs < 0L || hybridDurationMs < 0L) {
			throw new IllegalArgumentException("Counts and durations must be >= 0");
		}
	}

	public double strictPrecisionDelta() {
		return hybridReport.strictExactMatch().microPrecision()
				- javaOnlyReport.strictExactMatch().microPrecision();
	}

	public double strictRecallDelta() {
		return hybridReport.strictExactMatch().microRecall()
				- javaOnlyReport.strictExactMatch().microRecall();
	}

	public double strictMicroF1Delta() {
		return hybridReport.strictExactMatch().microF1()
				- javaOnlyReport.strictExactMatch().microF1();
	}

	public double strictMacroF1Delta() {
		return hybridReport.strictExactMatch().macroF1()
				- javaOnlyReport.strictExactMatch().macroF1();
	}

	public double overlapMicroF1Delta() {
		return hybridReport.overlapMatch().microF1()
				- javaOnlyReport.overlapMatch().microF1();
	}

	public double overlapMacroF1Delta() {
		return hybridReport.overlapMatch().macroF1()
				- javaOnlyReport.overlapMatch().macroF1();
	}

	@Override
	public String toString() {
		return "EvalComparisonReport{policyProfile=" + policyProfile
				+ ", hybridDetectionMode=" + hybridDetectionMode
				+ ", ollamaDegraded=" + ollamaDegraded
				+ ", caseCount=" + caseCount
				+ ", groundTruthSpanCount=" + groundTruthSpanCount
				+ ", javaOnlyDurationMs=" + javaOnlyDurationMs
				+ ", hybridDurationMs=" + hybridDurationMs + '}';
	}
}
