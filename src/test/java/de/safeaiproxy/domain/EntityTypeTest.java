package de.safeaiproxy.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EntityTypeTest {

	@Test
	void definesNineEntityTypesInExactTieBreakingOrder() {
		assertThat(EntityType.values()).containsExactly(
				EntityType.PERSON,
				EntityType.ORGANIZATION,
				EntityType.LOCATION,
				EntityType.EMAIL,
				EntityType.IBAN,
				EntityType.PHONE,
				EntityType.IP_ADDRESS,
				EntityType.SECRET,
				EntityType.INSURANCE_ID
		);
	}
}
