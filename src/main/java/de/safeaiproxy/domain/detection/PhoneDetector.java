package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic detector for German and international phone numbers ({@link EntityType#PHONE}).
 * <p>
 * Matching and false-positive rules:
 * <ul>
 *   <li>Accepts numbers starting with {@code +}, {@code 00}, or national {@code 0} (optionally
 *       wrapped in parentheses like {@code (030)}) using separators space, {@code -}, or {@code /}.</li>
 *   <li>Digit count (excluding separators and leading {@code +}) must be between 7 and 15 inclusive.</li>
 *   <li>Must NOT be preceded or followed by an ASCII letter or digit (or {@code .} immediately
 *       before/after digits, to avoid matching inside IPv4 addresses or dates like {@code 15.04.2026}).</li>
 *   <li>For national numbers starting with {@code 0} (not {@code +} or {@code 00}): MUST either
 *       contain at least one separator/parenthesis ({@code ' '}, {@code '-'}, {@code '/'}, {@code '('},
 *       {@code ')'}) OR have at least 10 digits (e.g. {@code 01701234567}).</li>
 *   <li>Rejects date formats ({@code DD.MM.YYYY}, {@code YYYY-MM-DD}, {@code DD/MM/YYYY}),
 *       IPv4 addresses, and bare numbers not starting with {@code +}, {@code 00}, or {@code 0}.</li>
 *   <li>Trims any trailing separator characters from the returned span bounds {@code [start, end)}.</li>
 * </ul>
 */
public final class PhoneDetector implements EntityDetector {

	private static final Pattern PHONE_PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9./-])(?:\\+|00|\\(0|0)[0-9][0-9 \\-/()]*(?![A-Za-z0-9]|\\.[0-9])"
	);

	private static final Pattern DATE_DOT = Pattern.compile("\\d{2}\\.\\d{2}\\.\\d{4}");
	private static final Pattern DATE_ISO = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
	private static final Pattern DATE_DASH = Pattern.compile("\\d{2}-\\d{2}-\\d{4}");
	private static final Pattern DATE_SLASH = Pattern.compile("\\d{2}/\\d{2}/\\d{4}");
	private static final Pattern IPV4 = Pattern.compile("(?:\\d{1,3}\\.){3}\\d{1,3}");

	@Override
	public EntityType supportedType() {
		return EntityType.PHONE;
	}

	/**
	 * Detects phone numbers in {@code text}.
	 *
	 * @param text input text (nullable; null or blank returns {@code List.of()})
	 * @return immutable list of {@link EntityType#PHONE} spans with {@link DetectionSource#DETERMINISTIC}
	 */
	@Override
	public List<TextSpan> detect(String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}
		List<TextSpan> spans = new ArrayList<>();
		Matcher matcher = PHONE_PATTERN.matcher(text);
		while (matcher.find()) {
			int start = matcher.start();
			int end = trimTrailingSeparators(text, start, matcher.end());
			if (end <= start) {
				continue;
			}
			// Reject match glued directly to an alphanumeric char or decimal dot-digit after trimming.
			if (end < text.length() && isDisallowedTrailingContext(text, end)) {
				continue;
			}
			String candidate = text.substring(start, end);
			if (isValidPhone(candidate)) {
				spans.add(new TextSpan(start, end, EntityType.PHONE, DetectionSource.DETERMINISTIC));
			}
		}
		return List.copyOf(spans);
	}

	private static int trimTrailingSeparators(String text, int start, int end) {
		int cursor = end;
		while (cursor > start && isSeparator(text.charAt(cursor - 1))) {
			cursor--;
		}
		return cursor;
	}

	private static boolean isDisallowedTrailingContext(String text, int end) {
		char next = text.charAt(end);
		if ((next >= '0' && next <= '9') || (next >= 'A' && next <= 'Z') || (next >= 'a' && next <= 'z')) {
			return true;
		}
		return next == '.' && end + 1 < text.length() && Character.isDigit(text.charAt(end + 1));
	}

	private static boolean isSeparator(char c) {
		return c == ' ' || c == '-' || c == '/' || c == '(' || c == ')';
	}

	private static boolean isValidPhone(String candidate) {
		int digitCount = 0;
		boolean hasSeparator = false;
		for (int i = 0; i < candidate.length(); i++) {
			char c = candidate.charAt(i);
			if (c >= '0' && c <= '9') {
				digitCount++;
			} else if (isSeparator(c)) {
				hasSeparator = true;
			}
		}
		if (digitCount < 7 || digitCount > 15) {
			return false;
		}
		if (DATE_DOT.matcher(candidate).matches()
				|| DATE_ISO.matcher(candidate).matches()
				|| DATE_DASH.matcher(candidate).matches()
				|| DATE_SLASH.matcher(candidate).matches()
				|| IPV4.matcher(candidate).matches()) {
			return false;
		}
		boolean startsWithInternational = candidate.startsWith("+") || candidate.startsWith("00");
		boolean startsWithNational = candidate.startsWith("0") || candidate.startsWith("(0");
		if (!startsWithInternational && !startsWithNational) {
			return false;
		}
		if (!startsWithInternational) {
			return hasSeparator || digitCount >= 10;
		}
		return true;
	}
}
