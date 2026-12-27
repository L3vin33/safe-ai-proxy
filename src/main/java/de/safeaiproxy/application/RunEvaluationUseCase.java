package de.safeaiproxy.application;

import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.domain.detection.DeterministicDetectionPipeline;
import de.safeaiproxy.domain.engine.SpanMerger;
import de.safeaiproxy.domain.evaluation.EvaluationCalculator;
import de.safeaiproxy.domain.evaluation.EvaluationReport;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Use case executing deterministic Java-only and Hybrid detection across the synthetic evaluation
 * dataset without creating any session or audit-log entries.
 * Short-circuits remaining LLM calls as soon as any invocation reports {@code degraded} and resets
 * the hybrid span set to deterministic Java-only results so degraded runs never mix partial LLM output.
 */
public final class RunEvaluationUseCase {

	private final EvalDatasetProvider datasetProvider;
	private final DeterministicDetectionPipeline deterministicPipeline;
	private final LlmEntityDetector llmEntityDetector;
	private final SpanMerger spanMerger;
	private final EvaluationCalculator evaluationCalculator;
	private final Clock clock;

	public RunEvaluationUseCase(
			EvalDatasetProvider datasetProvider,
			DeterministicDetectionPipeline deterministicPipeline,
			LlmEntityDetector llmEntityDetector,
			SpanMerger spanMerger,
			EvaluationCalculator evaluationCalculator,
			Clock clock
	) {
		this.datasetProvider = Objects.requireNonNull(datasetProvider, "datasetProvider must not be null");
		this.deterministicPipeline = Objects.requireNonNull(deterministicPipeline, "deterministicPipeline must not be null");
		this.llmEntityDetector = Objects.requireNonNull(llmEntityDetector, "llmEntityDetector must not be null");
		this.spanMerger = Objects.requireNonNull(spanMerger, "spanMerger must not be null");
		this.evaluationCalculator = Objects.requireNonNull(evaluationCalculator, "evaluationCalculator must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	/**
	 * Returns the number of synthetic scenarios without invoking any detector or LLM.
	 *
	 * @return dataset case count
	 */
	public int datasetCaseCount() {
		return datasetProvider.loadCases().size();
	}

	/**
	 * Evaluates Java-only and Hybrid detection on the synthetic dataset under {@code policyProfile}.
	 *
	 * @param policyProfile active policy profile
	 * @return immutable {@link EvalComparisonReport} with strict and 1:1 overlap metrics
	 */
	public EvalComparisonReport evaluate(PolicyProfile policyProfile) {
		Objects.requireNonNull(policyProfile, "policyProfile must not be null");
		List<EvalDatasetCase> cases = datasetProvider.loadCases();

		List<TextSpan> shiftedGroundTruth = new ArrayList<>();
		List<TextSpan> shiftedJavaOnly = new ArrayList<>();
		List<TextSpan> shiftedHybrid = new ArrayList<>();
		List<List<TextSpan>> javaOnlyPerCase = new ArrayList<>(cases.size());

		int offset = 0;
		Instant javaStartedAt = clock.instant();
		for (EvalDatasetCase datasetCase : cases) {
			String text = datasetCase.text();
			for (TextSpan gt : datasetCase.groundTruthSpans()) {
				if (policyProfile.supports(gt.entityType())) {
					shiftedGroundTruth.add(shiftSpan(gt, offset));
				}
			}

			List<TextSpan> detSpans = deterministicPipeline.detect(text, policyProfile);
			javaOnlyPerCase.add(detSpans);
			for (TextSpan span : detSpans) {
				shiftedJavaOnly.add(shiftSpan(span, offset));
			}
			offset += text.length() + 1;
		}
		long javaOnlyDurationMs = Math.max(0L, Duration.between(javaStartedAt, clock.instant()).toMillis());

		boolean degraded = false;
		DetectionMode hybridMode = DetectionMode.DETERMINISTIC;
		offset = 0;
		Instant hybridStartedAt = clock.instant();
		for (int i = 0; i < cases.size(); i++) {
			EvalDatasetCase datasetCase = cases.get(i);
			String text = datasetCase.text();
			List<TextSpan> javaSpans = javaOnlyPerCase.get(i);

			LlmDetectionResult llmResult = invokeLlmSafely(text, policyProfile);
			if (llmResult.degraded()) {
				degraded = true;
				hybridMode = DetectionMode.DETERMINISTIC;
				shiftedHybrid.clear();
				shiftedHybrid.addAll(shiftedJavaOnly);
				break;
			}

			hybridMode = llmResult.mode();
			List<TextSpan> combined = new ArrayList<>(javaSpans);
			for (TextSpan span : llmResult.spans()) {
				if (span != null
						&& policyProfile.supports(span.entityType())
						&& span.start() >= 0
						&& span.end() <= text.length()
						&& span.start() < span.end()) {
					combined.add(span);
				}
			}
			List<TextSpan> hybridSpans = spanMerger.merge(combined, text.length());
			for (TextSpan span : hybridSpans) {
				shiftedHybrid.add(shiftSpan(span, offset));
			}
			offset += text.length() + 1;
		}
		long hybridDurationMs = Math.max(0L, Duration.between(hybridStartedAt, clock.instant()).toMillis());

		EvaluationReport javaOnlyReport = evaluationCalculator.evaluate(shiftedGroundTruth, shiftedJavaOnly);
		EvaluationReport hybridReport = evaluationCalculator.evaluate(shiftedGroundTruth, shiftedHybrid);

		return new EvalComparisonReport(
				policyProfile,
				hybridMode,
				degraded,
				cases.size(),
				shiftedGroundTruth.size(),
				javaOnlyDurationMs,
				hybridDurationMs,
				javaOnlyReport,
				hybridReport
		);
	}

	private LlmDetectionResult invokeLlmSafely(String text, PolicyProfile policyProfile) {
		try {
			LlmDetectionResult result = llmEntityDetector.detect(text, policyProfile);
			return result == null ? LlmDetectionResult.degradedFallback() : result;
		} catch (RuntimeException ex) {
			return LlmDetectionResult.degradedFallback();
		}
	}

	private static TextSpan shiftSpan(TextSpan span, int offset) {
		return new TextSpan(span.start() + offset, span.end() + offset, span.entityType(), span.source());
	}
}
