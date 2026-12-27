package de.safeaiproxy.web.dto;

import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.engine.RehydrationResult;

import java.util.List;
import java.util.Map;

/**
 * Aggregated read-only view model rendered by {@code index.html}.
 *
 * @param activePolicy active policy profile
 * @param activePolicyLabelDe German label from {@link PolicyProfile#displayNameDe()}
 * @param hasSession whether an active RAM session is currently bound
 * @param detectionMode detection mode of the active session (nullable when idle)
 * @param detectionModeLabelDe German label of the detection mode (empty when idle)
 * @param ollamaDegraded {@code true} if the latest analysis degraded due to unreachable Ollama
 * @param originalText original text held in RAM for the active session
 * @param spans detected spans formatted for human-in-the-loop review
 * @param pseudonymizedText latest pseudonymized output (nullable before pseudonymization)
 * @param entityCounts entity counts from the latest pseudonymization
 * @param placeholderCount total number of placeholders currently stored in the session mapping
 * @param rehydrationResult result of the latest re-hydration submission (nullable)
 */
public record WorkbenchViewModel(
		PolicyProfile activePolicy,
		String activePolicyLabelDe,
		boolean hasSession,
		DetectionMode detectionMode,
		String detectionModeLabelDe,
		boolean ollamaDegraded,
		String originalText,
		List<SpanViewItem> spans,
		String pseudonymizedText,
		Map<EntityType, Integer> entityCounts,
		int placeholderCount,
		RehydrationResult rehydrationResult
) {
	public static WorkbenchViewModel empty(PolicyProfile activePolicy) {
		return new WorkbenchViewModel(
				activePolicy,
				activePolicy.displayNameDe(),
				false,
				null,
				"",
				false,
				"",
				List.of(),
				null,
				Map.of(),
				0,
				null
		);
	}

	/**
	 * Formats strictly non-sensitive metadata to prevent accidental plaintext leaks in logs.
	 *
	 * @return metadata-only string representation
	 */
	@Override
	public String toString() {
		return "WorkbenchViewModel{"
				+ "activePolicy=" + activePolicy
				+ ", hasSession=" + hasSession
				+ ", detectionMode=" + detectionMode
				+ ", ollamaDegraded=" + ollamaDegraded
				+ ", spanCount=" + (spans == null ? 0 : spans.size())
				+ ", hasPseudonymizedText=" + (pseudonymizedText != null)
				+ ", placeholderCount=" + placeholderCount
				+ ", hasRehydrationResult=" + (rehydrationResult != null)
				+ '}';
	}
}
