package de.safeaiproxy.domain.engine;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Consistently replaces non-overlapping {@link TextSpan} values with 1-based placeholders
 * of the form {@code [<ENTITY_TYPE>_<N>]}.
 * <p>
 * Rules:
 * <ul>
 *   <li><b>Validation:</b> Rejects {@code null} {@code text}, {@code spans}, or span elements
 *       ({@link NullPointerException}); rejects out-of-bounds spans ({@code end > text.length()})
 *       or overlapping spans ({@link IllegalArgumentException}). Input spans do NOT have to be
 *       pre-sorted — sort a defensive copy by {@code start}.</li>
 *   <li><b>Type-aware normalization (for deduplication within a session):</b>
 *       <ul>
 *         <li>{@code SECRET}: strictly case-sensitive ({@code value.trim()}).</li>
 *         <li>{@code IBAN}, {@code PHONE}, {@code INSURANCE_ID}: strip whitespace and separators
 *             ({@code -}, {@code /}, {@code (}, {@code )}, {@code .}), uppercase ({@link Locale#ROOT}).</li>
 *         <li>{@code PERSON}, {@code ORGANIZATION}, {@code LOCATION}, {@code EMAIL},
 *             {@code IP_ADDRESS}: trim, collapse consecutive whitespace to a single space,
 *             lowercase ({@link Locale#ROOT}).</li>
 *       </ul>
 *   </li>
 *   <li><b>Mapping key:</b> Strictly {@code (EntityType, normalizedValue)}. The first seen
 *       original substring is stored as the canonical replacement value.</li>
 *   <li><b>Collision protection:</b> Before assigning new placeholders, scan {@code text} AND
 *       all keys of {@code existingPlaceholderToOriginal} for literal
 *       {@code [(PERSON|ORGANIZATION|LOCATION|EMAIL|IBAN|PHONE|IP_ADDRESS|SECRET|INSURANCE_ID)_([1-9]\d*)]}
 *       tokens and reserve those indices so newly assigned placeholders skip any already-used index.</li>
 *   <li><b>Existing session map:</b> Reuses matching entries from
 *       {@code existingPlaceholderToOriginal} (keyed by parsed {@code EntityType} and normalized
 *       original value) and includes all existing entries in the returned map.</li>
 *   <li><b>entityCounts:</b> Total number of assigned placeholders per {@link EntityType}
 *       present in the resulting {@code placeholderToOriginal} map.</li>
 * </ul>
 */
public final class Pseudonymizer {

	private static final Pattern PLACEHOLDER_PATTERN =
			Pattern.compile(
					"\\[(PERSON|ORGANIZATION|LOCATION|EMAIL|IBAN|PHONE|IP_ADDRESS|SECRET|INSURANCE_ID)_([1-9]\\d*)\\]"
			);

	private static final Set<Character> COMPACT_SEPARATORS = Set.of('-', '/', '(', ')', '.');

	/**
	 * Pseudonymizes {@code text} using a fresh empty session mapping.
	 *
	 * @param text source text (non-null)
	 * @param spans non-overlapping spans (non-null)
	 * @return immutable {@link PseudonymizationResult}
	 */
	public PseudonymizationResult pseudonymize(String text, List<TextSpan> spans) {
		return pseudonymize(text, spans, Map.of());
	}

	/**
	 * Pseudonymizes {@code text} while reusing and preserving an existing session mapping.
	 *
	 * @param text source text (non-null)
	 * @param spans non-overlapping spans (non-null)
	 * @param existingPlaceholderToOriginal existing session map (non-null)
	 * @return immutable {@link PseudonymizationResult}
	 */
	public PseudonymizationResult pseudonymize(
			String text,
			List<TextSpan> spans,
			Map<String, String> existingPlaceholderToOriginal
	) {
		Objects.requireNonNull(text, "text must not be null");
		Objects.requireNonNull(spans, "spans must not be null");
		Objects.requireNonNull(existingPlaceholderToOriginal, "existingPlaceholderToOriginal must not be null");

		List<TextSpan> sorted = new ArrayList<>(spans);
		for (TextSpan span : sorted) {
			Objects.requireNonNull(span, "spans must not contain null elements");
		}
		sorted.sort(Comparator.comparingInt(TextSpan::start));

		int textLength = text.length();
		for (int i = 0; i < sorted.size(); i++) {
			TextSpan current = sorted.get(i);
			if (current.end() > textLength) {
				throw new IllegalArgumentException(
						"Span end (" + current.end() + ") exceeds text length (" + textLength + ")"
				);
			}
			if (i > 0 && current.start() < sorted.get(i - 1).end()) {
				throw new IllegalArgumentException("Spans must not overlap");
			}
		}

		Map<EntityType, Set<Integer>> reservedIndices = new EnumMap<>(EntityType.class);
		for (EntityType type : EntityType.values()) {
			reservedIndices.put(type, new TreeSet<>());
		}
		reserveIndicesFromText(text, reservedIndices);
		reserveIndicesFromMap(existingPlaceholderToOriginal, reservedIndices);

		Map<String, String> mapping = new LinkedHashMap<>(existingPlaceholderToOriginal);
		Map<EntityKey, String> reverseMap = new LinkedHashMap<>();
		for (Map.Entry<String, String> entry : existingPlaceholderToOriginal.entrySet()) {
			PlaceholderKey parsed = parsePlaceholder(entry.getKey());
			if (parsed != null) {
				String normalized = normalize(parsed.type(), entry.getValue());
				reverseMap.put(new EntityKey(parsed.type(), normalized), entry.getKey());
			}
		}

		StringBuilder sb = new StringBuilder(text.length());
		int lastEnd = 0;
		for (TextSpan span : sorted) {
			String original = span.extractFrom(text);
			sb.append(text, lastEnd, span.start());
			String placeholder = resolvePlaceholder(span, original, mapping, reverseMap, reservedIndices);
			sb.append(placeholder);
			lastEnd = span.end();
		}
		sb.append(text, lastEnd, textLength);

		Map<EntityType, Integer> entityCounts = new EnumMap<>(EntityType.class);
		for (Map.Entry<String, String> entry : mapping.entrySet()) {
			PlaceholderKey parsed = parsePlaceholder(entry.getKey());
			if (parsed != null) {
				entityCounts.merge(parsed.type(), 1, Integer::sum);
			}
		}

		return new PseudonymizationResult(sb.toString(), mapping, entityCounts);
	}

	private static void reserveIndicesFromText(String text, Map<EntityType, Set<Integer>> reservedIndices) {
		Matcher matcher = PLACEHOLDER_PATTERN.matcher(text);
		while (matcher.find()) {
			try {
				EntityType type = EntityType.valueOf(matcher.group(1));
				int index = Integer.parseInt(matcher.group(2));
				reservedIndices.get(type).add(index);
			} catch (NumberFormatException ignored) {
				// Indices exceeding Integer.MAX_VALUE cannot collide with newly allocated 1-based int indices.
			}
		}
	}

	private static void reserveIndicesFromMap(
			Map<String, String> existing,
			Map<EntityType, Set<Integer>> reservedIndices
	) {
		for (String key : existing.keySet()) {
			PlaceholderKey parsed = parsePlaceholder(key);
			if (parsed != null) {
				reservedIndices.get(parsed.type()).add(parsed.index());
			}
		}
	}

	private static String resolvePlaceholder(
			TextSpan span,
			String original,
			Map<String, String> mapping,
			Map<EntityKey, String> reverseMap,
			Map<EntityType, Set<Integer>> reservedIndices
	) {
		EntityType type = span.entityType();
		String normalized = normalize(type, original);
		EntityKey key = new EntityKey(type, normalized);
		String existing = reverseMap.get(key);
		if (existing != null) {
			return existing;
		}
		Set<Integer> reserved = reservedIndices.get(type);
		int index = 1;
		while (reserved.contains(index)) {
			index++;
		}
		reserved.add(index);
		String placeholder = "[" + type.name() + "_" + index + "]";
		mapping.put(placeholder, original);
		reverseMap.put(key, placeholder);
		return placeholder;
	}

	private static String normalize(EntityType type, String value) {
		switch (type) {
			case SECRET:
				return value.trim();
			case IBAN:
			case PHONE:
			case INSURANCE_ID:
				StringBuilder cleaned = new StringBuilder();
				for (char c : value.toCharArray()) {
					if (!COMPACT_SEPARATORS.contains(c) && !Character.isWhitespace(c) && !Character.isSpaceChar(c)) {
						cleaned.append(c);
					}
				}
				return cleaned.toString().toUpperCase(Locale.ROOT);
			default:
				return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
		}
	}

	private static PlaceholderKey parsePlaceholder(String key) {
		if (key == null) {
			return null;
		}
		Matcher matcher = PLACEHOLDER_PATTERN.matcher(key);
		if (!matcher.matches()) {
			return null;
		}
		try {
			EntityType type = EntityType.valueOf(matcher.group(1));
			int index = Integer.parseInt(matcher.group(2));
			return new PlaceholderKey(type, index);
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private record EntityKey(EntityType type, String normalizedValue) {
		@Override
		public boolean equals(Object other) {
			if (this == other) {
				return true;
			}
			if (!(other instanceof EntityKey otherKey)) {
				return false;
			}
			return type == otherKey.type() && normalizedValue.equals(otherKey.normalizedValue());
		}

		@Override
		public int hashCode() {
			return type.hashCode() * 31 + normalizedValue.hashCode();
		}
	}

	private record PlaceholderKey(EntityType type, int index) {
	}
}
