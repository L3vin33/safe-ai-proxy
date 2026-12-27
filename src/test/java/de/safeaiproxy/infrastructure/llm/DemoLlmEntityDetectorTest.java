package de.safeaiproxy.infrastructure.llm;

import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.application.LlmDetectionResult;
import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DemoLlmEntityDetectorTest {

	private final DemoLlmEntityDetector detector = new DemoLlmEntityDetector();

	@Test
	void detectsSyntheticPersonOrganizationAndLocationDeterministically() {
		String text = "Herr Max Mustermann arbeitet bei der Musterwerk GmbH in 12345 Musterstadt und besucht Berlin.";

		LlmDetectionResult first = detector.detect(text, PolicyProfile.GDPR_STANDARD);
		LlmDetectionResult second = detector.detect(text, PolicyProfile.GDPR_STANDARD);

		assertThat(first.mode()).isEqualTo(DetectionMode.DEMO);
		assertThat(first.degraded()).isFalse();
		assertThat(first).isEqualTo(second);
		assertThat(first.spans())
				.allSatisfy(span -> assertThat(span.source()).isEqualTo(DetectionSource.LLM))
				.extracting(span -> span.entityType() + ":" + span.extractFrom(text))
				.contains(
						"PERSON:Max Mustermann",
						"ORGANIZATION:Musterwerk GmbH",
						"LOCATION:Musterstadt",
						"LOCATION:Berlin"
				);
	}

	@Test
	void respectsPolicyProfileEnabledTypes() {
		String text = "Frau Erika Beispiel von der Beispielwerk AG in München.";

		LlmDetectionResult devLogs = detector.detect(text, PolicyProfile.DEV_LOGS);
		assertThat(devLogs.spans())
				.extracting(span -> span.entityType())
				.containsExactly(EntityType.PERSON);
	}

	@Test
	void handlesBlankAndNullInputsSafely() {
		assertThat(detector.detect("", PolicyProfile.GDPR_STANDARD).spans()).isEmpty();
		assertThat(detector.detect("   ", PolicyProfile.GDPR_STANDARD).spans()).isEmpty();
		assertThat(detector.detect(null, PolicyProfile.GDPR_STANDARD).spans()).isEmpty();
		assertThat(detector.detect("Herr Max Mustermann", null).spans()).isEmpty();
	}
}
