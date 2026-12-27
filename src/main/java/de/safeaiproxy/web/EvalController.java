package de.safeaiproxy.web;

import de.safeaiproxy.application.EvalComparisonReport;
import de.safeaiproxy.application.RunEvaluationUseCase;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.evaluation.EntityTypeMetrics;
import de.safeaiproxy.domain.evaluation.EvaluationMetrics;
import de.safeaiproxy.web.dto.EvalViewModel;
import de.safeaiproxy.web.dto.EvalViewModel.EntityTypeEvalRow;
import de.safeaiproxy.web.dto.EvalViewModel.MetricSummaryView;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Spring MVC controller exposing the synthetic Java-only vs. Hybrid evaluation suite ({@code /eval}).
 * {@code GET /eval} never invokes the LLM; evaluation runs explicitly on {@code POST /eval/run}
 * without creating any session or audit-log entries.
 */
@Controller
public class EvalController {

	public static final PolicyProfile DEFAULT_EVAL_POLICY = PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE;

	private final RunEvaluationUseCase runEvaluationUseCase;

	public EvalController(RunEvaluationUseCase runEvaluationUseCase) {
		this.runEvaluationUseCase = Objects.requireNonNull(runEvaluationUseCase, "runEvaluationUseCase must not be null");
	}

	@GetMapping("/eval")
	public String evalPage(Model model) {
		model.addAttribute("vm", EvalViewModel.empty(DEFAULT_EVAL_POLICY, runEvaluationUseCase.datasetCaseCount()));
		model.addAttribute("policyProfiles", PolicyProfile.values());
		return "eval";
	}

	@PostMapping("/eval/run")
	public String runEvaluation(
			@RequestParam(name = "policyProfile", required = false) String rawPolicyProfile,
			Model model
	) {
		PolicyProfile selectedPolicy = parsePolicyOrDefault(rawPolicyProfile);
		EvalComparisonReport report = runEvaluationUseCase.evaluate(selectedPolicy);
		model.addAttribute("vm", toViewModel(report));
		model.addAttribute("policyProfiles", PolicyProfile.values());
		return "eval";
	}

	private static PolicyProfile parsePolicyOrDefault(String rawPolicyProfile) {
		if (rawPolicyProfile == null || rawPolicyProfile.isBlank()) {
			return DEFAULT_EVAL_POLICY;
		}
		try {
			return PolicyProfile.valueOf(rawPolicyProfile.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return DEFAULT_EVAL_POLICY;
		}
	}

	private static EvalViewModel toViewModel(EvalComparisonReport report) {
		EvaluationMetrics javaStrict = report.javaOnlyReport().strictExactMatch();
		EvaluationMetrics hybridStrict = report.hybridReport().strictExactMatch();
		EvaluationMetrics javaOverlap = report.javaOnlyReport().overlapMatch();
		EvaluationMetrics hybridOverlap = report.hybridReport().overlapMatch();

		return new EvalViewModel(
				true,
				report.policyProfile(),
				report.policyProfile().displayNameDe(),
				report.caseCount(),
				report.groundTruthSpanCount(),
				report.hybridDetectionMode(),
				UiLabels.detectionModeLabelDe(report.hybridDetectionMode()),
				report.ollamaDegraded(),
				report.javaOnlyDurationMs(),
				report.hybridDurationMs(),
				toSummary(javaStrict, hybridStrict),
				toSummary(javaOverlap, hybridOverlap),
				toPerTypeRows(report.policyProfile(), javaStrict, hybridStrict),
				toPerTypeRows(report.policyProfile(), javaOverlap, hybridOverlap)
		);
	}

	private static MetricSummaryView toSummary(EvaluationMetrics javaMetrics, EvaluationMetrics hybridMetrics) {
		double precisionDelta = hybridMetrics.microPrecision() - javaMetrics.microPrecision();
		double recallDelta = hybridMetrics.microRecall() - javaMetrics.microRecall();
		double microF1Delta = hybridMetrics.microF1() - javaMetrics.microF1();
		double macroF1Delta = hybridMetrics.macroF1() - javaMetrics.macroF1();

		return new MetricSummaryView(
				javaMetrics.totalTruePositives(),
				javaMetrics.totalFalsePositives(),
				javaMetrics.totalFalseNegatives(),
				EvalViewModel.formatPercentDe(javaMetrics.microPrecision()),
				EvalViewModel.formatPercentDe(javaMetrics.microRecall()),
				EvalViewModel.formatPercentDe(javaMetrics.microF1()),
				EvalViewModel.formatPercentDe(javaMetrics.macroF1()),
				hybridMetrics.totalTruePositives(),
				hybridMetrics.totalFalsePositives(),
				hybridMetrics.totalFalseNegatives(),
				EvalViewModel.formatPercentDe(hybridMetrics.microPrecision()),
				EvalViewModel.formatPercentDe(hybridMetrics.microRecall()),
				EvalViewModel.formatPercentDe(hybridMetrics.microF1()),
				EvalViewModel.formatPercentDe(hybridMetrics.macroF1()),
				EvalViewModel.formatDeltaPpDe(precisionDelta),
				EvalViewModel.deltaBadgeClass(precisionDelta),
				EvalViewModel.formatDeltaPpDe(recallDelta),
				EvalViewModel.deltaBadgeClass(recallDelta),
				EvalViewModel.formatDeltaPpDe(microF1Delta),
				EvalViewModel.deltaBadgeClass(microF1Delta),
				EvalViewModel.formatDeltaPpDe(macroF1Delta),
				EvalViewModel.deltaBadgeClass(macroF1Delta)
		);
	}

	private static List<EntityTypeEvalRow> toPerTypeRows(
			PolicyProfile policyProfile,
			EvaluationMetrics javaMetrics,
			EvaluationMetrics hybridMetrics
	) {
		List<EntityTypeEvalRow> rows = new ArrayList<>(EntityType.values().length);
		for (EntityType type : EntityType.values()) {
			EntityTypeMetrics javaType = javaMetrics.perType().get(type);
			EntityTypeMetrics hybridType = hybridMetrics.perType().get(type);
			double f1Delta = hybridType.f1() - javaType.f1();
			rows.add(new EntityTypeEvalRow(
					UiLabels.entityTypeLabelDe(type),
					policyProfile.supports(type),
					javaType.truePositives(),
					javaType.falsePositives(),
					javaType.falseNegatives(),
					EvalViewModel.formatPercentDe(javaType.f1()),
					hybridType.truePositives(),
					hybridType.falsePositives(),
					hybridType.falseNegatives(),
					EvalViewModel.formatPercentDe(hybridType.f1()),
					EvalViewModel.formatDeltaPpDe(f1Delta),
					EvalViewModel.deltaBadgeClass(f1Delta)
			));
		}
		return rows;
	}
}
