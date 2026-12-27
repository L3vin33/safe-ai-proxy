package de.safeaiproxy.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PolicyProfileTest {

	@Test
	void configuresExactEnabledEntityTypesForAllProfiles() {
		assertThat(PolicyProfile.GDPR_STANDARD.enabledTypes())
				.containsExactlyInAnyOrder(
						EntityType.PERSON,
						EntityType.ORGANIZATION,
						EntityType.LOCATION,
						EntityType.EMAIL,
						EntityType.IBAN,
						EntityType.PHONE,
						EntityType.IP_ADDRESS,
						EntityType.SECRET
				);
		assertThat(PolicyProfile.GDPR_STANDARD.supports(EntityType.INSURANCE_ID)).isFalse();

		assertThat(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE.enabledTypes())
				.containsExactlyInAnyOrder(EntityType.values());
		assertThat(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE.supports(EntityType.INSURANCE_ID)).isTrue();

		assertThat(PolicyProfile.DEV_LOGS.enabledTypes())
				.containsExactlyInAnyOrder(
						EntityType.SECRET,
						EntityType.IP_ADDRESS,
						EntityType.EMAIL,
						EntityType.IBAN,
						EntityType.PHONE,
						EntityType.PERSON
				);
		assertThat(PolicyProfile.DEV_LOGS.supports(EntityType.ORGANIZATION)).isFalse();
		assertThat(PolicyProfile.DEV_LOGS.supports(EntityType.LOCATION)).isFalse();
		assertThat(PolicyProfile.DEV_LOGS.supports(EntityType.INSURANCE_ID)).isFalse();
	}

	@Test
	void exposesGermanLabelsUnmodifiableSetsAndNullSafeSupports() {
		for (PolicyProfile profile : PolicyProfile.values()) {
			assertThat(profile.displayNameDe()).isNotBlank();
			assertThat(profile.descriptionDe()).isNotBlank();
			assertThat(profile.supports(null)).isFalse();
			assertThatThrownBy(() -> profile.enabledTypes().add(EntityType.INSURANCE_ID))
					.isInstanceOf(UnsupportedOperationException.class);
		}
	}

	@Test
	void configuresExpectedMinLlmConfidenceThresholds() {
		assertThat(PolicyProfile.GDPR_STANDARD.minLlmConfidence()).isEqualTo(0.70);
		assertThat(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE.minLlmConfidence()).isEqualTo(0.55);
		assertThat(PolicyProfile.DEV_LOGS.minLlmConfidence()).isEqualTo(0.75);
		assertThat(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE.minLlmConfidence())
				.isLessThan(PolicyProfile.GDPR_STANDARD.minLlmConfidence())
				.isLessThan(PolicyProfile.DEV_LOGS.minLlmConfidence());
	}
}
