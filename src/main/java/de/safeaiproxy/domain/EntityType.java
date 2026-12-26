package de.safeaiproxy.domain;

/**
 * Supported sensitive entity types in exact tie-breaking ordinal order.
 * When spans conflict with equal source priority, length, and start index,
 * the type with the smaller {@link #ordinal()} wins.
 */
public enum EntityType {
	PERSON,
	ORGANIZATION,
	LOCATION,
	EMAIL,
	IBAN,
	PHONE,
	IP_ADDRESS,
	SECRET,
	INSURANCE_ID
}
