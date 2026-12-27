package de.safeaiproxy.web;

import de.safeaiproxy.application.AuditFilter;
import de.safeaiproxy.application.AuditRecord;
import de.safeaiproxy.application.AuditSourceType;
import de.safeaiproxy.application.DashboardMetrics;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.application.GetDashboardMetricsUseCase;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(DashboardController.class)
class DashboardControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private GetDashboardMetricsUseCase getDashboardMetricsUseCase;

	@Test
	void rendersEmptyDashboardStateWithoutResetButton() throws Exception {
		when(getDashboardMetricsUseCase.getMetrics(AuditFilter.all())).thenReturn(emptyMetrics());

		String html = mockMvc.perform(get("/dashboard"))
				.andExpect(status().isOk())
				.andExpect(view().name("dashboard"))
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);

		assertThat(html)
				.contains("Zero-Plaintext Metrik-Dashboard")
				.contains("Noch keine Audit-Einträge vorhanden")
				.doesNotContain("method=\"post\"")
				.doesNotContain("/dashboard/reset")
				.doesNotContain("Audit-Log zurücksetzen");
	}

	@Test
	void rendersPopulatedMetricsAndAppliesValidFilters() throws Exception {
		AuditRecord sample = new AuditRecord(
				1L,
				Instant.parse("2026-12-27T14:30:00Z"),
				PolicyProfile.DEV_LOGS,
				DetectionMode.DEMO,
				AuditSourceType.TEXT,
				1200,
				3,
				1,
				42L,
				Map.of(EntityType.SECRET, 2, EntityType.IP_ADDRESS, 1)
		);
		DashboardMetrics metrics = new DashboardMetrics(
				1L,
				3L,
				1L,
				42.0,
				Map.of(EntityType.SECRET, 2L, EntityType.IP_ADDRESS, 1L),
				Map.of(DetectionMode.DEMO, 1L),
				Map.of(PolicyProfile.DEV_LOGS, 1L),
				List.of(sample)
		);
		AuditFilter expectedFilter = new AuditFilter(PolicyProfile.DEV_LOGS, DetectionMode.DEMO);
		when(getDashboardMetricsUseCase.getMetrics(expectedFilter)).thenReturn(metrics);

		String html = mockMvc.perform(get("/dashboard")
						.param("policy", "DEV_LOGS")
						.param("mode", "DEMO"))
				.andExpect(status().isOk())
				.andExpect(view().name("dashboard"))
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);

		verify(getDashboardMetricsUseCase).getMetrics(expectedFilter);
		assertThat(html)
				.contains("42,0 ms")
				.contains("Geheimnis / Token")
				.contains("IP-Adresse")
				.contains("Dev / Logs")
				.contains("Demo-Modus")
				.contains("27.12.2026 14:30:00 UTC")
				.contains("sap-w-65")
				.contains("sap-w-35")
				.doesNotContain("style=");
	}

	@Test
	void treatsInvalidFilterParametersTolerantlyAsAllWithHttp200() throws Exception {
		when(getDashboardMetricsUseCase.getMetrics(AuditFilter.all())).thenReturn(emptyMetrics());

		mockMvc.perform(get("/dashboard")
						.param("policy", "UNKNOWN_POLICY")
						.param("mode", "INVALID_MODE"))
				.andExpect(status().isOk())
				.andExpect(view().name("dashboard"));

		verify(getDashboardMetricsUseCase).getMetrics(AuditFilter.all());
	}

	private static DashboardMetrics emptyMetrics() {
		return new DashboardMetrics(0L, 0L, 0L, 0.0, Map.of(), Map.of(), Map.of(), List.of());
	}
}
