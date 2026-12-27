package de.safeaiproxy.web;

import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.application.EvalComparisonReport;
import de.safeaiproxy.application.RunEvaluationUseCase;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.evaluation.EntityTypeMetrics;
import de.safeaiproxy.domain.evaluation.EvaluationMetrics;
import de.safeaiproxy.domain.evaluation.EvaluationReport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(EvalController.class)
class EvalControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private RunEvaluationUseCase runEvaluationUseCase;

	@Test
	void rendersEvalOverviewWithoutRunningEvaluation() throws Exception {
		when(runEvaluationUseCase.datasetCaseCount()).thenReturn(11);

		String html = mockMvc.perform(get("/eval"))
				.andExpect(status().isOk())
				.andExpect(view().name("eval"))
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);

		assertThat(html)
				.contains("Evaluation: Java-only vs. Hybrid")
				.contains("Evaluation starten")
				.contains("11 synthetische Szenarien");
		verify(runEvaluationUseCase).datasetCaseCount();
		verifyNoMoreInteractions(runEvaluationUseCase);
	}

	@Test
	void runsEvaluationWithExplicitAndTolerantFallbackPolicy() throws Exception {
		EvalComparisonReport report = sampleReport(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE, DetectionMode.DEMO, false, 0.5, 0.85);
		when(runEvaluationUseCase.evaluate(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE)).thenReturn(report);

		String html = mockMvc.perform(post("/eval/run").param("policyProfile", "UNKNOWN_POLICY"))
				.andExpect(status().isOk())
				.andExpect(view().name("eval"))
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);

		verify(runEvaluationUseCase).evaluate(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);
		assertThat(html)
				.contains("Strict Exact Match")
				.contains("1:1 Overlap-Match")
				.contains("Demo-Modus")
				.contains("50,0 %")
				.contains("85,0 %")
				.contains("+35,0 Pp")
				.contains("Versicherten-Nr.");
	}

	@Test
	void rendersDegradationBannerWhenOllamaIsUnavailable() throws Exception {
		EvalComparisonReport degraded = sampleReport(PolicyProfile.GDPR_STANDARD, DetectionMode.DETERMINISTIC, true, 0.6, 0.6);
		when(runEvaluationUseCase.evaluate(PolicyProfile.GDPR_STANDARD)).thenReturn(degraded);

		String html = mockMvc.perform(post("/eval/run").param("policyProfile", "GDPR_STANDARD"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);

		assertThat(html)
				.contains("Ollama nicht erreichbar – Hybrid-Lauf lief im deterministischen Fallback (Short-Circuit aktiv).")
				.contains("0,0 Pp")
				.contains("Inaktiv");
	}

	private static EvalComparisonReport sampleReport(
			PolicyProfile policy,
			DetectionMode mode,
			boolean degraded,
			double javaScore,
			double hybridScore
	) {
		EvaluationMetrics javaMetrics = buildMetrics(javaScore, 5, 1, 5);
		EvaluationMetrics hybridMetrics = buildMetrics(hybridScore, 9, 1, 1);
		return new EvalComparisonReport(
				policy,
				mode,
				degraded,
				11,
				10,
				12L,
				25L,
				new EvaluationReport(javaMetrics, javaMetrics),
				new EvaluationReport(hybridMetrics, hybridMetrics)
		);
	}

	private static EvaluationMetrics buildMetrics(double score, int tp, int fp, int fn) {
		Map<EntityType, EntityTypeMetrics> perType = new EnumMap<>(EntityType.class);
		for (EntityType type : EntityType.values()) {
			perType.put(type, new EntityTypeMetrics(type, tp, fp, fn, score, score, score));
		}
		return new EvaluationMetrics(tp, fp, fn, score, score, score, score, perType);
	}
}
