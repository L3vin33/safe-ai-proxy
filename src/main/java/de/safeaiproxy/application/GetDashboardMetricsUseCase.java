package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Use case computing aggregated dashboard KPIs and distributions from audit metadata.
 */
public final class GetDashboardMetricsUseCase {

	public static final int DEFAULT_RECENT_LIMIT = 25;

	private final AuditLogRepository auditLogRepository;

	public GetDashboardMetricsUseCase(AuditLogRepository auditLogRepository) {
		this.auditLogRepository = Objects.requireNonNull(auditLogRepository, "auditLogRepository must not be null");
	}

	/**
	 * Aggregates metrics for all audit entries matching {@code filter}.
	 *
	 * @param filter optional filter criteria (nullable means all)
	 * @return aggregated {@link DashboardMetrics} with at most {@value #DEFAULT_RECENT_LIMIT} recent entries
	 */
	public DashboardMetrics getMetrics(AuditFilter filter) {
		AuditFilter effectiveFilter = filter == null ? AuditFilter.all() : filter;
		List<AuditRecord> records = auditLogRepository.findAll(effectiveFilter);

		long totalRuns = records.size();
		long totalDetectedEntities = 0L;
		long totalManualEdits = 0L;
		long totalDurationMs = 0L;

		Map<EntityType, Long> countsByEntityType = new EnumMap<>(EntityType.class);
		for (EntityType type : EntityType.values()) {
			countsByEntityType.put(type, 0L);
		}
		Map<DetectionMode, Long> runsByDetectionMode = new EnumMap<>(DetectionMode.class);
		for (DetectionMode mode : DetectionMode.values()) {
			runsByDetectionMode.put(mode, 0L);
		}
		Map<PolicyProfile, Long> runsByPolicyProfile = new EnumMap<>(PolicyProfile.class);
		for (PolicyProfile profile : PolicyProfile.values()) {
			runsByPolicyProfile.put(profile, 0L);
		}

		for (AuditRecord record : records) {
			totalDetectedEntities += record.detectedEntityCount();
			totalManualEdits += record.manualEditsCount();
			totalDurationMs += record.durationMs();
			runsByDetectionMode.merge(record.detectionMode(), 1L, Long::sum);
			runsByPolicyProfile.merge(record.policyProfile(), 1L, Long::sum);
			for (Map.Entry<EntityType, Integer> entry : record.entityCounts().entrySet()) {
				countsByEntityType.merge(entry.getKey(), entry.getValue().longValue(), Long::sum);
			}
		}

		double averageDurationMs = totalRuns == 0L ? 0.0 : ((double) totalDurationMs) / totalRuns;
		List<AuditRecord> recent = records.size() <= DEFAULT_RECENT_LIMIT
				? records
				: records.subList(0, DEFAULT_RECENT_LIMIT);

		return new DashboardMetrics(
				totalRuns,
				totalDetectedEntities,
				totalManualEdits,
				averageDurationMs,
				countsByEntityType,
				runsByDetectionMode,
				runsByPolicyProfile,
				recent
		);
	}
}
