package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.List;

/**
 * Contract for deterministic entity detectors operating on raw input text.
 * Implementations must be stateless, thread-safe, and free of external dependencies.
 */
public interface EntityDetector {

	/**
	 * Returns the single {@link EntityType} produced by this detector.
	 *
	 * @return supported entity type (non-null)
	 */
	EntityType supportedType();

	/**
	 * Detects all matching entities in {@code text}.
	 * Null or blank text must return an empty immutable list.
	 * Every returned {@link TextSpan} must use {@code DetectionSource.DETERMINISTIC},
	 * {@link #supportedType()}, and valid half-open bounds {@code [start, end)}.
	 *
	 * @param text input text (nullable)
	 * @return immutable list of detected spans ordered by appearance
	 */
	List<TextSpan> detect(String text);
}
