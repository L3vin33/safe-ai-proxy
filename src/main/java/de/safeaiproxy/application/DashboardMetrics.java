package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Aggregated read-only metrics computed from zero-plaintext audit log metadata.
 *
 * @param totalRuns total number of matching audit runs
 * @param totalDetectedEntities sum of detected entities across matching runs
 * @param totalManualEdits sum of manual edits across matching runs
 * @param averageDurationMs mean detection duration in milliseconds ({@code 0.0} when empty)
 * @param countsByEntityType cumulative counts per {@link EntityType}
 * @param runsByDetectionMode run counts per {@link DetectionMode}
 * @param runsByPolicyProfile run counts per {@link PolicyProfile}
 * @param recentEntries most recent matching audit records (newest first, capped)
 */
public record DashboardMetrics(
		long totalRuns,
		long totalDetectedEntities,
		long totalManualEdits,
		double averageDurationMs,
		Map<EntityType, Long> countsByEntityType,
		Map<DetectionMode, Long> runsByDetectionMode,
		Map<PolicyProfile, Long> runsByPolicyProfile,
		List<AuditRecord> recentEntries
) {
	public DashboardMetrics {
		countsByEntityType = copyEnumMap(countsByEntityType, EntityType.class);
		runsByDetectionMode = copyEnumMap(runsByDetectionMode, DetectionMode.class);
		runsByPolicyProfile = copyEnumMap(runsByPolicyProfile, PolicyProfile.class);
		recentEntries = recentEntries == null ? List.of() : List.copyOf(recentEntries);
	}

	private static <K extends Enum<K>> Map<K, Long> copyEnumMap(Map<K, Long> source, Class<K> keyType) {
		EnumMap<K, Long> copy = new EnumMap<>(keyType);
		if (source != null) {
			copy.putAll(source);
		}
		return Collections.unmodifiableMap(copy);
	}
}
