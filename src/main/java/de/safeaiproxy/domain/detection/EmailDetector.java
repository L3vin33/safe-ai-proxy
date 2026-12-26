package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic detector for standard email addresses ({@link EntityType#EMAIL}).
 * <p>
 * Matching rules:
 * <ul>
 *   <li>Matches standard addresses of the form {@code local@domain.tld} where the local part
 *       uses {@code [A-Za-z0-9._%+-]+}, domain labels use {@code [A-Za-z0-9-]+} separated by
 *       dots (no consecutive dots, no leading/trailing dot or hyphen in domain labels), and the
 *       top-level domain has at least 2 ASCII letters ({@code [A-Za-z]{2,}}).</li>
 *   <li>Must NOT be preceded by an alphanumeric or email local-part character
 *       ({@code A-Za-z0-9._%+-}) and must NOT be followed by {@code A-Za-z0-9-} or a dot
 *       followed by an alphanumeric character (so trailing sentence punctuation like
 *       {@code .}, {@code ,}, {@code ;}, {@code )}, {@code >} is excluded).</li>
 *   <li>Handles handles like {@code @user} and incomplete domains like {@code a@b} as non-matches.</li>
 * </ul>
 */
public final class EmailDetector implements EntityDetector {

	/**
	 * Regex for standard email addresses:
	 * - local part: [A-Za-z0-9._%+-]+, no leading dot, no trailing dot, no consecutive dots
	 * - domain: labels of [A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])? separated by single dots
	 * - TLD: [A-Za-z]{2,}
	 * - Boundaries: not preceded by [A-Za-z0-9._%+-], not followed by [A-Za-z0-9-] or dot+alphanumeric
	 */
	private static final Pattern PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9._%+-])" +
			"[A-Za-z0-9_%+-]+(?:\\.[A-Za-z0-9_%+-]+)*" +
			"@" +
			"[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?" +
			"(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*" +
			"\\.[A-Za-z]{2,}" +
			"(?![A-Za-z0-9-])" +
			"(?!\\.[A-Za-z0-9])"
	);

	@Override
	public EntityType supportedType() {
		return EntityType.EMAIL;
	}

	/**
	 * Detects email addresses in {@code text}.
	 *
	 * @param text input text (nullable; null or blank returns {@code List.of()})
	 * @return immutable list of {@link EntityType#EMAIL} spans with {@link DetectionSource#DETERMINISTIC}
	 */
	@Override
	public List<TextSpan> detect(String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}
		List<TextSpan> spans = new ArrayList<>();
		Matcher matcher = PATTERN.matcher(text);
		while (matcher.find()) {
			int start = matcher.start();
			int end = matcher.end();
			spans.add(new TextSpan(start, end, EntityType.EMAIL, DetectionSource.DETERMINISTIC));
		}
		return List.copyOf(spans);
	}
}
