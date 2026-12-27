package de.safeaiproxy.web.dto;

import java.util.List;

/**
 * Read-only view model rendered by {@code dashboard.html}.
 * Contains strictly aggregated metadata (no plaintext, originals, or pseudonyms).
 */
public record DashboardViewModel(
		long totalRuns,
		long totalDetectedEntities,
		long totalManualEdits,
		String averageDurationMsDe,
		List<DistributionBarItem> entityTypeBars,
		List<DistributionBarItem> detectionModeBars,
		List<DistributionBarItem> policyProfileBars,
		List<AuditEntryRow> recentEntries,
		String selectedPolicyName,
		String selectedModeName,
		boolean filterActive
) {
	/**
	 * One horizontal distribution row rendered with CSS width step classes (0..100 in steps of 5).
	 */
	public record DistributionBarItem(
			String labelDe,
			long count,
			int percentage,
			int widthStep
	) {
		/**
		 * Computes a rounded width step in {@code {0, 5, 10, ..., 100}}, ensuring non-zero
		 * counts remain visible with at least {@code 5}.
		 */
		public static DistributionBarItem of(String labelDe, long count, long total) {
			if (total <= 0L || count <= 0L) {
				return new DistributionBarItem(labelDe, count, 0, 0);
			}
			int pct = (int) Math.round((count * 100.0) / total);
			int clampedPct = Math.max(0, Math.min(100, pct));
			int step = (int) (Math.round(clampedPct / 5.0) * 5);
			if (step == 0) {
				step = 5;
			}
			return new DistributionBarItem(labelDe, count, clampedPct, Math.min(100, step));
		}
	}

	/**
	 * Metadata-only table row for one recent audit log entry.
	 */
	public record AuditEntryRow(
			String createdAtUtcDe,
			String policyLabelDe,
			String modeLabelDe,
			String sourceLabelDe,
			int inputCharCount,
			int detectedEntityCount,
			int manualEditsCount,
			long durationMs
	) {
	}

	@Override
	public String toString() {
		return "DashboardViewModel{"
				+ "totalRuns=" + totalRuns
				+ ", totalDetectedEntities=" + totalDetectedEntities
				+ ", totalManualEdits=" + totalManualEdits
				+ ", recentEntryCount=" + (recentEntries == null ? 0 : recentEntries.size())
				+ ", selectedPolicyName=" + selectedPolicyName
				+ ", selectedModeName=" + selectedModeName
				+ ", filterActive=" + filterActive
				+ '}';
	}
}
