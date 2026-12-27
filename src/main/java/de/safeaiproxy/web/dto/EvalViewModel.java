package de.safeaiproxy.web.dto;

import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.domain.PolicyProfile;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable SSR view model for the Java-only vs. Hybrid evaluation page ({@code /eval}).
 */
public record EvalViewModel(
		boolean hasResult,
		PolicyProfile selectedPolicy,
		String selectedPolicyLabelDe,
		int caseCount,
		int groundTruthSpanCount,
		DetectionMode hybridMode,
		String hybridModeLabelDe,
		boolean ollamaDegraded,
		long javaOnlyDurationMs,
		long hybridDurationMs,
		MetricSummaryView strictSummary,
		MetricSummaryView overlapSummary,
		List<EntityTypeEvalRow> strictPerType,
		List<EntityTypeEvalRow> overlapPerType
) {
	public EvalViewModel {
		Objects.requireNonNull(selectedPolicy, "selectedPolicy must not be null");
		Objects.requireNonNull(selectedPolicyLabelDe, "selectedPolicyLabelDe must not be null");
		strictPerType = strictPerType == null ? List.of() : List.copyOf(strictPerType);
		overlapPerType = overlapPerType == null ? List.of() : List.copyOf(overlapPerType);
	}

	public static EvalViewModel empty(PolicyProfile selectedPolicy, int caseCount) {
		return new EvalViewModel(
				false,
				selectedPolicy,
				selectedPolicy.displayNameDe(),
				caseCount,
				0,
				null,
				"",
				false,
				0L,
				0L,
				null,
				null,
				List.of(),
				List.of()
		);
	}

	public static String formatPercentDe(double value) {
		return String.format(Locale.GERMAN, "%.1f %%", value * 100.0);
	}

	public static String formatDeltaPpDe(double delta) {
		double pp = delta * 100.0;
		if (Math.abs(pp) < 0.05) {
			return "0,0 Pp";
		}
		return String.format(Locale.GERMAN, "%+.1f Pp", pp);
	}

	public static String deltaBadgeClass(double delta) {
		double pp = delta * 100.0;
		if (pp >= 0.05) {
			return "text-bg-success";
		}
		if (pp <= -0.05) {
			return "text-bg-danger";
		}
		return "text-bg-secondary";
	}

	@Override
	public String toString() {
		return "EvalViewModel{hasResult=" + hasResult
				+ ", selectedPolicy=" + selectedPolicy
				+ ", caseCount=" + caseCount
				+ ", groundTruthSpanCount=" + groundTruthSpanCount
				+ ", hybridMode=" + hybridMode
				+ ", ollamaDegraded=" + ollamaDegraded + '}';
	}

	public record MetricSummaryView(
			int javaTp,
			int javaFp,
			int javaFn,
			String javaPrecisionDe,
			String javaRecallDe,
			String javaMicroF1De,
			String javaMacroF1De,
			int hybridTp,
			int hybridFp,
			int hybridFn,
			String hybridPrecisionDe,
			String hybridRecallDe,
			String hybridMicroF1De,
			String hybridMacroF1De,
			String precisionDeltaDe,
			String precisionDeltaClass,
			String recallDeltaDe,
			String recallDeltaClass,
			String microF1DeltaDe,
			String microF1DeltaClass,
			String macroF1DeltaDe,
			String macroF1DeltaClass
	) {
	}

	public record EntityTypeEvalRow(
			String labelDe,
			boolean activeInPolicy,
			int javaTp,
			int javaFp,
			int javaFn,
			String javaF1De,
			int hybridTp,
			int hybridFp,
			int hybridFn,
			String hybridF1De,
			String f1DeltaDe,
			String f1DeltaClass
	) {
	}
}
