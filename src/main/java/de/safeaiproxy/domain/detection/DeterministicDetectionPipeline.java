package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.domain.engine.SpanMerger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Runs all policy-enabled deterministic {@link EntityDetector} instances and resolves overlaps
 * via {@link SpanMerger}.
 */
public final class DeterministicDetectionPipeline {

	private final List<EntityDetector> detectors;
	private final SpanMerger spanMerger;

	/**
	 * Creates a pipeline with custom detectors and merger.
	 *
	 * @param detectors detector list (non-null; elements non-null)
	 * @param spanMerger overlap resolver (non-null)
	 */
	public DeterministicDetectionPipeline(List<EntityDetector> detectors, SpanMerger spanMerger) {
		Objects.requireNonNull(detectors, "detectors must not be null");
		for (EntityDetector detector : detectors) {
			Objects.requireNonNull(detector, "detector element must not be null");
		}
		this.detectors = List.copyOf(detectors);
		this.spanMerger = Objects.requireNonNull(spanMerger, "spanMerger must not be null");
	}

	/**
	 * Creates the default pipeline with all 6 built-in deterministic detectors.
	 *
	 * @return default pipeline instance
	 */
	public static DeterministicDetectionPipeline withDefaultDetectors() {
		return new DeterministicDetectionPipeline(
				List.of(
						new EmailDetector(),
						new IbanDetector(),
						new PhoneDetector(),
						new IpAddressDetector(),
						new SecretDetector(),
						new InsuranceIdDetector()
				),
				new SpanMerger()
		);
	}

	/**
	 * Runs enabled detectors for {@code profile} against {@code text} and merges the results.
	 *
	 * @param text input text (nullable; null or blank returns {@code List.of()})
	 * @param profile active policy profile (non-null)
	 * @return immutable non-overlapping list of spans sorted ascending by {@code start}
	 */
	public List<TextSpan> detect(String text, PolicyProfile profile) {
		Objects.requireNonNull(profile, "profile must not be null");
		if (text == null || text.isBlank()) {
			return List.of();
		}
		List<TextSpan> candidates = new ArrayList<>();
		for (EntityDetector detector : detectors) {
			if (profile.supports(detector.supportedType())) {
				candidates.addAll(detector.detect(text));
			}
		}
		return spanMerger.merge(candidates, text.length());
	}
}
