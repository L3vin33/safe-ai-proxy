package de.safeaiproxy.domain;

/**
 * Origin of a detected {@link TextSpan} with explicit conflict priority:
 * {@code MANUAL > DETERMINISTIC > LLM}.
 */
public enum DetectionSource {
	MANUAL(3),
	DETERMINISTIC(2),
	LLM(1);

	private final int priority;

	DetectionSource(int priority) {
		this.priority = priority;
	}

	/**
	 * Returns the numeric conflict priority (higher value wins).
	 *
	 * @return priority level ({@code MANUAL=3}, {@code DETERMINISTIC=2}, {@code LLM=1})
	 */
	public int priority() {
		return priority;
	}
}
