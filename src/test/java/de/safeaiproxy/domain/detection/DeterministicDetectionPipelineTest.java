package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeterministicDetectionPipelineTest {

	private final DeterministicDetectionPipeline pipeline = DeterministicDetectionPipeline.withDefaultDetectors();

	@Test
	void returnsEmptyListForNullOrBlankTextAndRejectsNullProfile() {
		assertThat(pipeline.detect(null, PolicyProfile.GDPR_STANDARD)).isEmpty();
		assertThat(pipeline.detect("   ", PolicyProfile.GDPR_STANDARD)).isEmpty();
		assertThatThrownBy(() -> pipeline.detect("test", null))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	void filtersInsuranceIdAccordingToPolicyProfile() {
		String text = "Mail: max.muster@example.org, KVNR: A123456780, IP: 192.0.2.1";

		List<TextSpan> gdpr = pipeline.detect(text, PolicyProfile.GDPR_STANDARD);
		assertThat(gdpr).extracting(TextSpan::entityType)
				.containsExactly(EntityType.EMAIL, EntityType.IP_ADDRESS);

		List<TextSpan> healthcare = pipeline.detect(text, PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);
		assertThat(healthcare).extracting(TextSpan::entityType)
				.containsExactly(EntityType.EMAIL, EntityType.INSURANCE_ID, EntityType.IP_ADDRESS);

		List<TextSpan> devLogs = pipeline.detect(text, PolicyProfile.DEV_LOGS);
		assertThat(devLogs).extracting(TextSpan::entityType)
				.containsExactly(EntityType.EMAIL, EntityType.IP_ADDRESS);
	}
}
