package de.safeaiproxy.domain.engine;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single-pass linear re-hydrator restoring known {@code [<ENTITY_TYPE>_<N>]} placeholders
 * back to their canonical original values.
 * <p>
 * Security &amp; correctness contract:
 * <ul>
 *   <li>Performs <b>exactly one linear scan</b> using {@link Matcher#appendReplacement} and
 *       {@link Matcher#appendTail} with {@link Matcher#quoteReplacement} so:
 *       <ul>
 *         <li>Original values containing placeholder-like text (e.g. {@code [PERSON_2]}) are
 *             NEVER re-scanned (placeholder-injection proof).</li>
 *         <li>Original values containing {@code $} or {@code \} are inserted literally.</li>
 *       </ul>
 *   </li>
 *   <li>Matches strictly known {@link de.safeaiproxy.domain.EntityType} placeholders:
 *       {@code \[(PERSON|ORGANIZATION|LOCATION|EMAIL|IBAN|PHONE|IP_ADDRESS|SECRET|INSURANCE_ID)_([1-9]\d*)\]}.</li>
 *   <li>If matched placeholder exists in {@code placeholderToOriginal}: replaces it with the mapped
 *       original value and increments {@code replacedCount}.</li>
 *   <li>If matched placeholder is missing: leaves it unchanged in the text and records it in
 *       {@code unknownPlaceholders} (deduplicated, preserving order of first appearance).</li>
 *   <li>Non-entity brackets such as {@code [INFO]}, {@code [0]}, {@code [TODO_1]}, or
 *       {@code [PERSON_0]} are left unchanged and MUST NOT be added to {@code unknownPlaceholders}.</li>
 * </ul>
 */
public final class Rehydrator {

	private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile(
			"\\[(PERSON|ORGANIZATION|LOCATION|EMAIL|IBAN|PHONE|IP_ADDRESS|SECRET|INSURANCE_ID)_([1-9]\\d*)\\]"
	);

	/**
	 * Re-hydrates {@code text} in a single linear pass using {@code placeholderToOriginal}.
	 *
	 * @param text cloud AI response text (non-null)
	 * @param placeholderToOriginal active session mapping (non-null)
	 * @return immutable {@link RehydrationResult}
	 */
	public RehydrationResult rehydrate(String text, Map<String, String> placeholderToOriginal) {
		Objects.requireNonNull(text, "text must not be null");
		Objects.requireNonNull(placeholderToOriginal, "placeholderToOriginal must not be null");

		Matcher matcher = PLACEHOLDER_PATTERN.matcher(text);

		StringBuilder sb = new StringBuilder(text.length());
		Set<String> unknown = new LinkedHashSet<>();
		int replacedCount = 0;

		while (matcher.find()) {
			String token = matcher.group();
			if (placeholderToOriginal.containsKey(token)) {
				matcher.appendReplacement(sb, Matcher.quoteReplacement(placeholderToOriginal.get(token)));
				replacedCount++;
			} else {
				matcher.appendReplacement(sb, Matcher.quoteReplacement(token));
				unknown.add(token);
			}
		}
		matcher.appendTail(sb);

		return new RehydrationResult(sb.toString(), replacedCount, new ArrayList<>(unknown));
	}
}
