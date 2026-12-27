package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetDashboardMetricsUseCaseTest {

	@Test
	void returnsZeroedMetricsWhenAuditLogIsEmpty() {
		GetDashboardMetricsUseCase useCase = new GetDashboardMetricsUseCase(new InMemoryStubAuditRepo(List.of()));

		DashboardMetrics metrics = useCase.getMetrics(null);

		assertThat(metrics.totalRuns()).isZero();
		assertThat(metrics.totalDetectedEntities()).isZero();
		assertThat(metrics.totalManualEdits()).isZero();
		assertThat(metrics.averageDurationMs()).isEqualTo(0.0);
		assertThat(metrics.recentEntries()).isEmpty();
		assertThat(metrics.countsByEntityType()).containsOnlyKeys(EntityType.values());
		assertThat(metrics.countsByEntityType().values()).allMatch(v -> v == 0L);
		assertThat(metrics.runsByDetectionMode()).containsOnlyKeys(DetectionMode.values());
		assertThat(metrics.runsByPolicyProfile()).containsOnlyKeys(PolicyProfile.values());
	}

	@Test
	void aggregatesTotalsDistributionsAverageDurationAndCapsRecentListAt25() {
		List<AuditRecord> records = new ArrayList<>();
		Instant base = Instant.parse("2026-12-27T12:00:00Z");
		for (int i = 0; i < 30; i++) {
			PolicyProfile policy = (i % 2 == 0) ? PolicyProfile.GDPR_STANDARD : PolicyProfile.DEV_LOGS;
			DetectionMode mode = (i % 3 == 0) ? DetectionMode.DETERMINISTIC : DetectionMode.DEMO;
			records.add(new AuditRecord(
					(long) (30 - i),
					base.minusSeconds(i * 60L),
					policy,
					mode,
					AuditSourceType.TEXT,
					100 + i,
					2,
					i % 2,
					20L,
					Map.of(EntityType.PERSON, 1, EntityType.EMAIL, 1)
			));
		}

		InMemoryStubAuditRepo repo = new InMemoryStubAuditRepo(records);
		GetDashboardMetricsUseCase useCase = new GetDashboardMetricsUseCase(repo);

		DashboardMetrics metrics = useCase.getMetrics(AuditFilter.all());

		assertThat(metrics.totalRuns()).isEqualTo(30L);
		assertThat(metrics.totalDetectedEntities()).isEqualTo(60L);
		assertThat(metrics.totalManualEdits()).isEqualTo(15L);
		assertThat(metrics.averageDurationMs()).isEqualTo(20.0);
		assertThat(metrics.countsByEntityType().get(EntityType.PERSON)).isEqualTo(30L);
		assertThat(metrics.countsByEntityType().get(EntityType.EMAIL)).isEqualTo(30L);
		assertThat(metrics.countsByEntityType().get(EntityType.IBAN)).isZero();
		assertThat(metrics.runsByPolicyProfile().get(PolicyProfile.GDPR_STANDARD)).isEqualTo(15L);
		assertThat(metrics.runsByPolicyProfile().get(PolicyProfile.DEV_LOGS)).isEqualTo(15L);
		assertThat(metrics.runsByDetectionMode().get(DetectionMode.DETERMINISTIC)).isEqualTo(10L);
		assertThat(metrics.runsByDetectionMode().get(DetectionMode.DEMO)).isEqualTo(20L);
		assertThat(metrics.recentEntries()).hasSize(GetDashboardMetricsUseCase.DEFAULT_RECENT_LIMIT);

		AuditFilter filter = new AuditFilter(PolicyProfile.DEV_LOGS, DetectionMode.DEMO);
		DashboardMetrics filtered = useCase.getMetrics(filter);
		assertThat(filtered.totalRuns()).isEqualTo(10L);
		assertThat(repo.lastFilter).isEqualTo(filter);
	}

	@Test
	void auditRecordValidatesNonNegativeValuesAndPositiveCounts() {
		Instant now = Instant.parse("2026-12-27T12:00:00Z");
		assertThatThrownBy(() -> new AuditRecord(
				null, now, PolicyProfile.GDPR_STANDARD, DetectionMode.DEMO, AuditSourceType.TEXT,
				-1, 0, 0, 0L, Map.of()
		)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AuditRecord(
				null, now, PolicyProfile.GDPR_STANDARD, DetectionMode.DEMO, AuditSourceType.TEXT,
				10, 0, 0, -5L, Map.of()
		)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AuditRecord(
				null, now, PolicyProfile.GDPR_STANDARD, DetectionMode.DEMO, AuditSourceType.TEXT,
				10, 0, 0, 0L, Map.of(EntityType.PERSON, 0)
		)).isInstanceOf(IllegalArgumentException.class);
	}

	private static final class InMemoryStubAuditRepo implements AuditLogRepository {
		private final List<AuditRecord> data;
		private AuditFilter lastFilter;

		private InMemoryStubAuditRepo(List<AuditRecord> data) {
			this.data = data;
		}

		@Override
		public AuditRecord save(AuditRecord record) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<AuditRecord> findById(long id) {
			return data.stream().filter(r -> r.id() != null && r.id() == id).findFirst();
		}

		@Override
		public List<AuditRecord> findAll(AuditFilter filter) {
			this.lastFilter = filter;
			return data.stream()
					.filter(r -> filter.policyProfile() == null || r.policyProfile() == filter.policyProfile())
					.filter(r -> filter.detectionMode() == null || r.detectionMode() == filter.detectionMode())
					.toList();
		}

		@Override
		public long countAll() {
			return data.size();
		}
	}
}
