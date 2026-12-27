package de.safeaiproxy.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Policy profiles controlling which {@link EntityType} values are active during detection
 * and the minimum confidence threshold required for LLM-detected spans.
 */
public enum PolicyProfile {
	GDPR_STANDARD(
			"DSGVO-Standard",
			EnumSet.of(
					EntityType.PERSON,
					EntityType.ORGANIZATION,
					EntityType.LOCATION,
					EntityType.EMAIL,
					EntityType.IBAN,
					EntityType.PHONE,
					EntityType.IP_ADDRESS,
					EntityType.SECRET
			),
			0.70
	),
	HEALTHCARE_CUSTOMER_SERVICE(
			"Gesundheitsdaten / Kundenservice",
			EnumSet.allOf(EntityType.class),
			0.55
	),
	DEV_LOGS(
			"Dev / Logs",
			EnumSet.of(
					EntityType.SECRET,
					EntityType.IP_ADDRESS,
					EntityType.EMAIL,
					EntityType.IBAN,
					EntityType.PHONE,
					EntityType.PERSON
			),
			0.75
	);

	private final String displayNameDe;
	private final Set<EntityType> enabledTypes;
	private final double minLlmConfidence;

	PolicyProfile(String displayNameDe, Set<EntityType> enabledTypes, double minLlmConfidence) {
		this.displayNameDe = displayNameDe;
		this.enabledTypes = Collections.unmodifiableSet(EnumSet.copyOf(enabledTypes));
		this.minLlmConfidence = minLlmConfidence;
	}

	/**
	 * Returns the German display label for the UI.
	 *
	 * @return German profile name
	 */
	public String displayNameDe() {
		return displayNameDe;
	}

	/**
	 * Returns an unmodifiable set of entity types enabled in this profile.
	 *
	 * @return unmodifiable set of enabled types
	 */
	public Set<EntityType> enabledTypes() {
		return enabledTypes;
	}

	/**
	 * Returns the minimum confidence threshold required to accept an LLM-detected span.
	 *
	 * @return confidence threshold in {@code [0.0, 1.0]}
	 */
	public double minLlmConfidence() {
		return minLlmConfidence;
	}

	/**
	 * Returns whether {@code type} is active under this policy profile.
	 *
	 * @param type entity type to check (nullable)
	 * @return {@code true} if {@code type} is non-null and enabled
	 */
	public boolean supports(EntityType type) {
		return type != null && enabledTypes.contains(type);
	}
}
