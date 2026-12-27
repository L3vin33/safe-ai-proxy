package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.detection.DeterministicDetectionPipeline;
import de.safeaiproxy.domain.engine.SpanMerger;
import de.safeaiproxy.domain.evaluation.EvaluationCalculator;
import de.safeaiproxy.infrastructure.eval.ClasspathEvalDatasetProvider;
import de.safeaiproxy.infrastructure.llm.DemoLlmEntityDetector;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class RunEvaluationUseCaseTest {

	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-27T18:00:00Z"), ZoneOffset.UTC);

	private final EvalDatasetProvider datasetProvider = new ClasspathEvalDatasetProvider(new ObjectMapper());

	@Test
	void producesDeterministicPositiveHybridDeltaWithoutOverfittingToOneHundredPercent() {
		RunEvaluationUseCase useCase = new RunEvaluationUseCase(
				datasetProvider,
				DeterministicDetectionPipeline.withDefaultDetectors(),
				new DemoLlmEntityDetector(),
				new SpanMerger(),
				new EvaluationCalculator(),
				FIXED_CLOCK
		);

		assertThat(useCase.datasetCaseCount()).isEqualTo(11);

		EvalComparisonReport first = useCase.evaluate(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);
		EvalComparisonReport second = useCase.evaluate(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);

		assertThat(first).isEqualTo(second);
		assertThat(first.ollamaDegraded()).isFalse();
		assertThat(first.hybridDetectionMode()).isEqualTo(DetectionMode.DEMO);
		assertThat(first.strictMicroF1Delta()).isGreaterThan(0.0);
		assertThat(first.strictMacroF1Delta()).isGreaterThan(0.0);
		assertThat(first.overlapMicroF1Delta()).isGreaterThan(0.0);
		// Anti-overfitting check: context-only PERSON/ORGANIZATION cases stay undetected by demo regex mock
		assertThat(first.hybridReport().strictExactMatch().microRecall()).isLessThan(1.0);
		assertThat(first.toString()).contains("HEALTHCARE_CUSTOMER_SERVICE");
	}

	@Test
	void shortCircuitsRemainingCasesWhenFirstLlmCallDegrades() {
		AtomicInteger calls = new AtomicInteger();
		LlmEntityDetector degradedDetector = (text, profile) -> {
			calls.incrementAndGet();
			return LlmDetectionResult.degradedFallback();
		};
		RunEvaluationUseCase useCase = new RunEvaluationUseCase(
				datasetProvider,
				DeterministicDetectionPipeline.withDefaultDetectors(),
				degradedDetector,
				new SpanMerger(),
				new EvaluationCalculator(),
				FIXED_CLOCK
		);

		EvalComparisonReport report = useCase.evaluate(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);

		assertThat(calls.get()).isEqualTo(1);
		assertThat(report.ollamaDegraded()).isTrue();
		assertThat(report.hybridDetectionMode()).isEqualTo(DetectionMode.DETERMINISTIC);
		assertThat(report.hybridReport()).isEqualTo(report.javaOnlyReport());
		assertThat(report.strictMicroF1Delta()).isZero();
	}

	@Test
	void shortCircuitsRemainingCasesWhenFirstLlmCallThrowsRuntimeException() {
		AtomicInteger calls = new AtomicInteger();
		LlmEntityDetector failingDetector = (text, profile) -> {
			calls.incrementAndGet();
			throw new IllegalStateException("Ollama unreachable");
		};
		RunEvaluationUseCase useCase = new RunEvaluationUseCase(
				datasetProvider,
				DeterministicDetectionPipeline.withDefaultDetectors(),
				failingDetector,
				new SpanMerger(),
				new EvaluationCalculator(),
				FIXED_CLOCK
		);

		EvalComparisonReport report = useCase.evaluate(PolicyProfile.GDPR_STANDARD);

		assertThat(calls.get()).isEqualTo(1);
		assertThat(report.ollamaDegraded()).isTrue();
		assertThat(report.hybridDetectionMode()).isEqualTo(DetectionMode.DETERMINISTIC);
		assertThat(report.hybridReport()).isEqualTo(report.javaOnlyReport());
	}

	@Test
	void resetsHybridReportToJavaOnlyAndShortCircuitsWhenMidRunLlmCallDegrades() {
		DemoLlmEntityDetector demoDetector = new DemoLlmEntityDetector();
		AtomicInteger calls = new AtomicInteger();
		AtomicInteger firstCaseSpans = new AtomicInteger();
		LlmEntityDetector midRunDegradingDetector = (text, profile) -> {
			int invocation = calls.incrementAndGet();
			if (invocation == 1) {
				LlmDetectionResult firstResult = demoDetector.detect(text, profile);
				firstCaseSpans.set(firstResult.spans().size());
				return firstResult;
			}
			return LlmDetectionResult.degradedFallback();
		};
		RunEvaluationUseCase useCase = new RunEvaluationUseCase(
				datasetProvider,
				DeterministicDetectionPipeline.withDefaultDetectors(),
				midRunDegradingDetector,
				new SpanMerger(),
				new EvaluationCalculator(),
				FIXED_CLOCK
		);

		EvalComparisonReport report = useCase.evaluate(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);

		assertThat(firstCaseSpans.get()).isGreaterThan(0);
		assertThat(calls.get()).isEqualTo(2);
		assertThat(report.ollamaDegraded()).isTrue();
		assertThat(report.hybridDetectionMode()).isEqualTo(DetectionMode.DETERMINISTIC);
		assertThat(report.hybridReport()).isEqualTo(report.javaOnlyReport());
		assertThat(report.strictMicroF1Delta()).isZero();
		assertThat(report.overlapMicroF1Delta()).isZero();
	}

	@Test
	void filtersGroundTruthAccordingToSelectedPolicyProfile() {
		RunEvaluationUseCase useCase = new RunEvaluationUseCase(
				datasetProvider,
				DeterministicDetectionPipeline.withDefaultDetectors(),
				new DemoLlmEntityDetector(),
				new SpanMerger(),
				new EvaluationCalculator(),
				FIXED_CLOCK
		);

		EvalComparisonReport devLogs = useCase.evaluate(PolicyProfile.DEV_LOGS);
		EvalComparisonReport healthcare = useCase.evaluate(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);

		assertThat(devLogs.groundTruthSpanCount()).isLessThan(healthcare.groundTruthSpanCount());
		for (EntityType disabled : new EntityType[]{
				EntityType.ORGANIZATION,
				EntityType.LOCATION,
				EntityType.INSURANCE_ID
		}) {
			var metrics = devLogs.hybridReport().strictExactMatch().perType().get(disabled);
			assertThat(metrics.truePositives() + metrics.falsePositives() + metrics.falseNegatives()).isZero();
		}
	}
}
