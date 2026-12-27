package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Zero-plaintext metadata record persisted in the audit log.
 * Contains strictly counts, timestamps, durations, and enum values.
 *
 * @param id persisted database identifier (nullable before first insert)
 * @param createdAt UTC timestamp of the initial analysis
 * @param policyProfile policy profile used during analysis
 * @param detectionMode detection mode used during analysis
 * @param sourceType input source type ({@code TEXT} or {@code PDF})
 * @param inputCharCount number of characters in the analyzed input
 * @param detectedEntityCount number of active/detected entities consistent with {@code entityCounts}
 * @param manualEditsCount cumulative manual edits (newly added manual spans + deselected spans)
 * @param durationMs non-negative detection duration in milliseconds
 * @param entityCounts positive entity counts per {@link EntityType}
 */
public record AuditRecord(
		Long id,
		Instant createdAt,
		PolicyProfile policyProfile,
		DetectionMode detectionMode,
		AuditSourceType sourceType,
		int inputCharCount,
		int detectedEntityCount,
		int manualEditsCount,
		long durationMs,
		Map<EntityType, Integer> entityCounts
) {
	public AuditRecord {
		Objects.requireNonNull(createdAt, "createdAt must not be null");
		Objects.requireNonNull(policyProfile, "policyProfile must not be null");
		Objects.requireNonNull(detectionMode, "detectionMode must not be null");
		Objects.requireNonNull(sourceType, "sourceType must not be null");
		if (inputCharCount < 0) {
			throw new IllegalArgumentException("inputCharCount must be >= 0");
		}
		if (detectedEntityCount < 0) {
			throw new IllegalArgumentException("detectedEntityCount must be >= 0");
		}
		if (manualEditsCount < 0) {
			throw new IllegalArgumentException("manualEditsCount must be >= 0");
		}
		if (durationMs < 0) {
			throw new IllegalArgumentException("durationMs must be >= 0");
		}
		EnumMap<EntityType, Integer> copy = new EnumMap<>(EntityType.class);
		if (entityCounts != null) {
			for (Map.Entry<EntityType, Integer> entry : entityCounts.entrySet()) {
				EntityType type = Objects.requireNonNull(entry.getKey(), "entityCounts key must not be null");
				Integer count = Objects.requireNonNull(entry.getValue(), "entityCounts value must not be null");
				if (count <= 0) {
					throw new IllegalArgumentException("entityCounts value must be > 0 for " + type);
				}
				copy.put(type, count);
			}
		}
		entityCounts = Collections.unmodifiableMap(copy);
	}

	/**
	 * Aggregates exact counts per {@link EntityType} from a span list, omitting zero entries.
	 *
	 * @param spans span list to aggregate (nullable)
	 * @return unmodifiable map containing only entity types with count {@code > 0}
	 */
	public static Map<EntityType, Integer> countByEntityType(List<TextSpan> spans) {
		if (spans == null || spans.isEmpty()) {
			return Map.of();
		}
		EnumMap<EntityType, Integer> counts = new EnumMap<>(EntityType.class);
		for (TextSpan span : spans) {
			if (span != null && span.entityType() != null) {
				counts.merge(span.entityType(), 1, Integer::sum);
			}
		}
		return Collections.unmodifiableMap(counts);
	}

	/**
	 * Returns a copy with updated review counts while preserving the original analysis metadata.
	 *
	 * @param newDetectedEntityCount updated entity count
	 * @param newManualEditsCount updated manual edits count
	 * @param newEntityCounts updated per-type counts
	 * @return updated audit record copy
	 */
	public AuditRecord withUpdatedReview(
			int newDetectedEntityCount,
			int newManualEditsCount,
			Map<EntityType, Integer> newEntityCounts
	) {
		return new AuditRecord(
				id,
				createdAt,
				policyProfile,
				detectionMode,
				sourceType,
				inputCharCount,
				newDetectedEntityCount,
				newManualEditsCount,
				durationMs,
				newEntityCounts
		);
	}

	@Override
	public String toString() {
		return "AuditRecord{"
				+ "id=" + id
				+ ", createdAt=" + createdAt
				+ ", policyProfile=" + policyProfile
				+ ", detectionMode=" + detectionMode
				+ ", sourceType=" + sourceType
				+ ", inputCharCount=" + inputCharCount
				+ ", detectedEntityCount=" + detectedEntityCount
				+ ", manualEditsCount=" + manualEditsCount
				+ ", durationMs=" + durationMs
				+ ", entityCounts=" + entityCounts
				+ '}';
	}
}
