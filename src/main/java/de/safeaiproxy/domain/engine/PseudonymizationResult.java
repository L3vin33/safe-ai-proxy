package de.safeaiproxy.domain.engine;

import de.safeaiproxy.domain.EntityType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable result of pseudonymizing input text.
 *
 * @param pseudonymizedText text with detected spans replaced by {@code [<ENTITY_TYPE>_<N>]} placeholders
 * @param placeholderToOriginal unmodifiable mapping from placeholder token to canonical original value
 * @param entityCounts unmodifiable count of distinct assigned placeholders per {@link EntityType}
 */
public record PseudonymizationResult(
		String pseudonymizedText,
		Map<String, String> placeholderToOriginal,
		Map<EntityType, Integer> entityCounts
) {
	/**
	 * Validates non-null components and creates defensive unmodifiable copies.
	 */
	public PseudonymizationResult {
		Objects.requireNonNull(pseudonymizedText, "pseudonymizedText must not be null");
		Objects.requireNonNull(placeholderToOriginal, "placeholderToOriginal must not be null");
		Objects.requireNonNull(entityCounts, "entityCounts must not be null");
		placeholderToOriginal = Collections.unmodifiableMap(new LinkedHashMap<>(placeholderToOriginal));
		EnumMap<EntityType, Integer> countsCopy = new EnumMap<>(EntityType.class);
		countsCopy.putAll(entityCounts);
		entityCounts = Collections.unmodifiableMap(countsCopy);
	}

	/**
	 * Formats strictly non-sensitive metadata to prevent accidental plaintext or mapping leaks.
	 *
	 * @return metadata-only string representation
	 */
	@Override
	public String toString() {
		return "PseudonymizationResult{"
				+ "pseudonymizedLength=" + pseudonymizedText.length()
				+ ", placeholderCount=" + placeholderToOriginal.size()
				+ ", entityCounts=" + entityCounts
				+ '}';
	}
}
