package de.safeaiproxy.infrastructure.config;

import de.safeaiproxy.application.AnalyzePdfUseCase;
import de.safeaiproxy.application.AnalyzeTextUseCase;
import de.safeaiproxy.application.AuditLogRepository;
import de.safeaiproxy.application.DeleteSessionUseCase;
import de.safeaiproxy.application.EvalDatasetProvider;
import de.safeaiproxy.application.GetDashboardMetricsUseCase;
import de.safeaiproxy.application.LlmEntityDetector;
import de.safeaiproxy.application.PdfTextExtractor;
import de.safeaiproxy.application.RehydrateResponseUseCase;
import de.safeaiproxy.application.ReviewAndPseudonymizeUseCase;
import de.safeaiproxy.application.RunEvaluationUseCase;
import de.safeaiproxy.application.SessionStore;
import de.safeaiproxy.domain.detection.DeterministicDetectionPipeline;
import de.safeaiproxy.domain.engine.Pseudonymizer;
import de.safeaiproxy.domain.engine.Rehydrator;
import de.safeaiproxy.domain.engine.SpanMerger;
import de.safeaiproxy.domain.evaluation.EvaluationCalculator;
import de.safeaiproxy.infrastructure.llm.LlmTextSpanMatcher;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/**
 * Central Spring configuration wiring pure Java domain engines and application use cases
 * with infrastructure adapters.
 */
@Configuration
@EnableConfigurationProperties({OllamaProperties.class, SessionProperties.class})
public class SafeAiProxyConfig {

	@Bean
	public Clock systemClock() {
		return Clock.systemUTC();
	}

	@Bean
	public SpanMerger spanMerger() {
		return new SpanMerger();
	}

	@Bean
	public DeterministicDetectionPipeline deterministicDetectionPipeline() {
		return DeterministicDetectionPipeline.withDefaultDetectors();
	}

	@Bean
	public Pseudonymizer pseudonymizer() {
		return new Pseudonymizer();
	}

	@Bean
	public Rehydrator rehydrator() {
		return new Rehydrator();
	}

	@Bean
	public EvaluationCalculator evaluationCalculator() {
		return new EvaluationCalculator();
	}

	@Bean
	public LlmTextSpanMatcher llmTextSpanMatcher() {
		return new LlmTextSpanMatcher();
	}

	@Bean
	public RestClient ollamaRestClient(RestClient.Builder builder, OllamaProperties properties) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(properties.connectTimeout());
		requestFactory.setReadTimeout(properties.readTimeout());
		return builder
				.baseUrl(properties.baseUrl())
				.requestFactory(requestFactory)
				.build();
	}

	@Bean
	public AnalyzeTextUseCase analyzeTextUseCase(
			DeterministicDetectionPipeline deterministicPipeline,
			LlmEntityDetector llmEntityDetector,
			SessionStore sessionStore,
			SpanMerger spanMerger,
			AuditLogRepository auditLogRepository,
			Clock systemClock
	) {
		return new AnalyzeTextUseCase(
				deterministicPipeline,
				llmEntityDetector,
				sessionStore,
				spanMerger,
				auditLogRepository,
				systemClock
		);
	}

	@Bean
	public AnalyzePdfUseCase analyzePdfUseCase(
			PdfTextExtractor pdfTextExtractor,
			AnalyzeTextUseCase analyzeTextUseCase
	) {
		return new AnalyzePdfUseCase(pdfTextExtractor, analyzeTextUseCase);
	}

	@Bean
	public ReviewAndPseudonymizeUseCase reviewAndPseudonymizeUseCase(
			SessionStore sessionStore,
			SpanMerger spanMerger,
			Pseudonymizer pseudonymizer,
			AuditLogRepository auditLogRepository,
			Clock systemClock
	) {
		return new ReviewAndPseudonymizeUseCase(
				sessionStore,
				spanMerger,
				pseudonymizer,
				auditLogRepository,
				systemClock
		);
	}

	@Bean
	public RehydrateResponseUseCase rehydrateResponseUseCase(
			SessionStore sessionStore,
			Rehydrator rehydrator
	) {
		return new RehydrateResponseUseCase(sessionStore, rehydrator);
	}

	@Bean
	public DeleteSessionUseCase deleteSessionUseCase(SessionStore sessionStore) {
		return new DeleteSessionUseCase(sessionStore);
	}

	@Bean
	public GetDashboardMetricsUseCase getDashboardMetricsUseCase(AuditLogRepository auditLogRepository) {
		return new GetDashboardMetricsUseCase(auditLogRepository);
	}

	@Bean
	public RunEvaluationUseCase runEvaluationUseCase(
			EvalDatasetProvider datasetProvider,
			DeterministicDetectionPipeline deterministicPipeline,
			LlmEntityDetector llmEntityDetector,
			SpanMerger spanMerger,
			EvaluationCalculator evaluationCalculator,
			Clock systemClock
	) {
		return new RunEvaluationUseCase(
				datasetProvider,
				deterministicPipeline,
				llmEntityDetector,
				spanMerger,
				evaluationCalculator,
				systemClock
		);
	}
}
