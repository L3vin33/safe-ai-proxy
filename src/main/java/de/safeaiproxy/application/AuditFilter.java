package de.safeaiproxy.application;

import de.safeaiproxy.domain.PolicyProfile;

/**
 * Optional metadata filter for querying audit log entries and dashboard metrics.
 *
 * @param policyProfile optional policy profile filter (nullable means all)
 * @param detectionMode optional detection mode filter (nullable means all)
 */
public record AuditFilter(
		PolicyProfile policyProfile,
		DetectionMode detectionMode
) {
	/**
	 * Returns an unrestricted filter matching all audit entries.
	 *
	 * @return filter with null constraints
	 */
	public static AuditFilter all() {
		return new AuditFilter(null, null);
	}

	/**
	 * Returns whether any filter criterion is active.
	 *
	 * @return {@code true} if policy profile or detection mode is set
	 */
	public boolean isActive() {
		return policyProfile != null || detectionMode != null;
	}
}
