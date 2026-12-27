package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable RAM-only representation of an active pseudonymization session.
 * {@link #toString()} intentionally omits all plaintext, pseudonymized text, and mappings.
 *
 * @param id opaque session identifier
 * @param originalText original input text held exclusively in RAM
 * @param policyProfile active policy profile for the latest analysis
 * @param detectionMode detection mode used for the latest analysis
 * @param ollamaDegraded {@code true} if Ollama was unavailable during the latest analysis
 * @param detectedSpans merged spans available for human-in-the-loop review
 * @param activeSpans spans selected and applied in the latest pseudonymization
 * @param pseudonymizedText latest pseudonymized output (nullable until pseudonymized)
 * @param placeholderToOriginal mapping of placeholders to canonical original values (RAM-only)
 * @param entityCounts counts per entity type from the latest pseudonymization
 * @param lastAccessedAt timestamp of last read or write access
 * @param auditRecordId opaque identifier of the linked metadata-only audit log entry (nullable)
 * @param manualAddedCount cumulative count of newly added effective {@code MANUAL} spans in this analysis turn
 */
public record ProxySession(
		UUID id,
		String originalText,
		PolicyProfile policyProfile,
		DetectionMode detectionMode,
		boolean ollamaDegraded,
		List<TextSpan> detectedSpans,
		List<TextSpan> activeSpans,
		String pseudonymizedText,
		Map<String, String> placeholderToOriginal,
		Map<EntityType, Integer> entityCounts,
		Instant lastAccessedAt,
		Long auditRecordId,
		int manualAddedCount
) {
	public ProxySession {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(originalText, "originalText must not be null");
		Objects.requireNonNull(policyProfile, "policyProfile must not be null");
		Objects.requireNonNull(detectionMode, "detectionMode must not be null");
		Objects.requireNonNull(lastAccessedAt, "lastAccessedAt must not be null");
		if (manualAddedCount < 0) {
			throw new IllegalArgumentException("manualAddedCount must be >= 0");
		}
		detectedSpans = detectedSpans == null ? List.of() : List.copyOf(detectedSpans);
		activeSpans = activeSpans == null ? List.of() : List.copyOf(activeSpans);
		placeholderToOriginal = placeholderToOriginal == null ? Map.of() : Map.copyOf(placeholderToOriginal);
		entityCounts = entityCounts == null ? Map.of() : Map.copyOf(entityCounts);
	}

	/**
	 * Returns a copy with updated {@code lastAccessedAt}.
	 *
	 * @param timestamp new access timestamp
	 * @return updated session copy
	 */
	public ProxySession withLastAccessedAt(Instant timestamp) {
		return new ProxySession(
				id,
				originalText,
				policyProfile,
				detectionMode,
				ollamaDegraded,
				detectedSpans,
				activeSpans,
				pseudonymizedText,
				placeholderToOriginal,
				entityCounts,
				timestamp,
				auditRecordId,
				manualAddedCount
		);
	}

	/**
	 * Returns a copy with updated detected spans and manual-added count, resetting any prior
	 * pseudonymized output while preserving existing placeholder mappings for multi-turn consistency.
	 *
	 * @param newDetectedSpans updated merged span list
	 * @param newManualAddedCount updated cumulative manual-added count
	 * @param timestamp new access timestamp
	 * @return updated session copy
	 */
	public ProxySession withDetectedSpans(
			List<TextSpan> newDetectedSpans,
			int newManualAddedCount,
			Instant timestamp
	) {
		return new ProxySession(
				id,
				originalText,
				policyProfile,
				detectionMode,
				ollamaDegraded,
				newDetectedSpans,
				newDetectedSpans,
				null,
				placeholderToOriginal,
				Map.of(),
				timestamp,
				auditRecordId,
				newManualAddedCount
		);
	}

	/**
	 * Returns a copy containing the result of a pseudonymization run.
	 *
	 * @param newActiveSpans spans applied during pseudonymization
	 * @param newPseudonymizedText generated pseudonymized text
	 * @param newPlaceholderToOriginal updated cumulative placeholder mapping
	 * @param newEntityCounts entity type counts for this pseudonymization run
	 * @param timestamp new access timestamp
	 * @return updated session copy
	 */
	public ProxySession withPseudonymizationResult(
			List<TextSpan> newActiveSpans,
			String newPseudonymizedText,
			Map<String, String> newPlaceholderToOriginal,
			Map<EntityType, Integer> newEntityCounts,
			Instant timestamp
	) {
		return new ProxySession(
				id,
				originalText,
				policyProfile,
				detectionMode,
				ollamaDegraded,
				detectedSpans,
				newActiveSpans,
				newPseudonymizedText,
				newPlaceholderToOriginal,
				newEntityCounts,
				timestamp,
				auditRecordId,
				manualAddedCount
		);
	}

	/**
	 * Formats strictly non-sensitive metadata to prevent accidental plaintext or mapping leaks.
	 *
	 * @return metadata-only string representation
	 */
	@Override
	public String toString() {
		return "ProxySession{"
				+ "id=" + id
				+ ", auditRecordId=" + auditRecordId
				+ ", policyProfile=" + policyProfile
				+ ", detectionMode=" + detectionMode
				+ ", ollamaDegraded=" + ollamaDegraded
				+ ", detectedSpanCount=" + detectedSpans.size()
				+ ", activeSpanCount=" + activeSpans.size()
				+ ", manualAddedCount=" + manualAddedCount
				+ ", placeholderCount=" + placeholderToOriginal.size()
				+ ", lastAccessedAt=" + lastAccessedAt
				+ '}';
	}
}
