package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic detector for health insurance IDs ({@link EntityType#INSURANCE_ID}).
 * <p>
 * Dual-tier detection rules:
 * <ol>
 *   <li><b>German KVNR without context keyword:</b> Matches {@code [A-Za-z]\d{9}} (with optional
 *       single space or hyphen separators between digits/letter) ONLY when the official German
 *       KVNR Mod-10 check digit is valid:
 *       <ul>
 *         <li>Normalize to uppercase and strip spaces/hyphens (10 chars: letter + 9 digits).</li>
 *         <li>Map leading letter {@code A=01 .. Z=26} to 2 decimal digits, append the first 8 digits
 *             to form 10 digits {@code d[0..9]}.</li>
 *         <li>Multiply each digit alternatingly by weights {@code 1, 2, 1, 2, 1, 2, 1, 2, 1, 2}.</li>
 *         <li>For each product {@code p}, take its digit sum ({@code p >= 10 ? p / 10 + p % 10 : p}).</li>
 *         <li>Sum all 10 digit sums; {@code checkDigit = sum % 10}. Valid iff {@code checkDigit == d_last}.</li>
 *         <li><b>Worked example:</b> {@code A123456780}: {@code A=01} &rarr;
 *             {@code [0,1,1,2,3,4,5,6,7,8]} &times; {@code [1,2,1,2,1,2,1,2,1,2]} =
 *             {@code [0,2,1,4,3,8,5,12,7,16]} &rarr; digit sums
 *             {@code 0+2+1+4+3+8+5+3+7+7 = 40} &rarr; {@code 40 % 10 = 0} &rarr; matches {@code 0} (VALID).
 *             Counterexample: {@code A123456789} &rarr; {@code 0 != 9} (INVALID without context).</li>
 *       </ul>
 *   </li>
 *   <li><b>With context keyword within &plusmn;40 characters (case-insensitive):</b>
 *       Keywords: {@code KVNR}, {@code Versichertennummer}, {@code Versicherungsnummer},
 *       {@code Krankenkasse}, {@code GKV}, {@code PKV}, {@code Vers.-Nr.}.
 *       Accepts any structurally matching {@code [A-Za-z]\d{9}} (even with invalid check digit)
 *       AND alphanumeric insurance IDs of length 8–12 containing at least one digit (excluding
 *       the keyword itself and pure prose words).</li>
 * </ol>
 */
public final class InsuranceIdDetector implements EntityDetector {

	@Override
	public EntityType supportedType() {
		return EntityType.INSURANCE_ID;
	}

	/**
	 * Detects insurance IDs in {@code text}.
	 *
	 * @param text input text (nullable; null or blank returns {@code List.of()})
	 * @return immutable list of {@link EntityType#INSURANCE_ID} spans with {@link DetectionSource#DETERMINISTIC}
	 */
	@Override
	public List<TextSpan> detect(String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}

		List<TextSpan> accepted = new ArrayList<>();

		// Tier 1: German KVNR pattern with optional separators.
		for (Matcher m = KVNR_PATTERN.matcher(text); m.find(); ) {
			int start = m.start();
			int end = m.end();
			String normalized = normalize(m.group());
			if (isValidMod10(normalized) || hasContextKeyword(text, start, end)) {
				accepted.add(new TextSpan(start, end, EntityType.INSURANCE_ID, DetectionSource.DETERMINISTIC));
			}
		}

		// Tier 2: alphanumeric IDs of 8-12 chars with at least one digit.
		for (Matcher m = ALNUM_ID_PATTERN.matcher(text); m.find(); ) {
			int start = m.start();
			int end = m.end();
			String match = m.group();
			if (!containsDigit(match)) {
				continue;
			}
			if (isContextKeyword(match)) {
				continue;
			}
			if (overlapsAccepted(accepted, start, end)) {
				continue;
			}
			if (hasContextKeyword(text, start, end)) {
				accepted.add(new TextSpan(start, end, EntityType.INSURANCE_ID, DetectionSource.DETERMINISTIC));
			}
		}

		accepted.sort(Comparator.comparingInt(TextSpan::start));
		return List.copyOf(accepted);
	}

	private static final Pattern KVNR_PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9])[A-Za-z][ -]?\\d(?:[ -]?\\d){8}(?![A-Za-z0-9])");

	private static final Pattern ALNUM_ID_PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9])[A-Za-z0-9]{8,12}(?![A-Za-z0-9])");

	private static final List<String> CONTEXT_KEYWORDS = List.of(
			"kvnr", "versichertennummer", "versicherungsnummer", "krankenkasse",
			"gkv", "pkv", "vers.-nr.");

	private static final int[] WEIGHTS = {1, 2, 1, 2, 1, 2, 1, 2, 1, 2};

	private static String normalize(String raw) {
		return raw.toUpperCase(Locale.ROOT).replace(" ", "").replace("-", "");
	}

	private static boolean isValidMod10(String normalized) {
		if (normalized.length() != 10) {
			return false;
		}
		char letter = normalized.charAt(0);
		if (letter < 'A' || letter > 'Z') {
			return false;
		}
		int letterValue = letter - 'A' + 1;
		StringBuilder digits = new StringBuilder();
		digits.append(letterValue / 10).append(letterValue % 10);
		for (int i = 1; i < 9; i++) {
			digits.append(normalized.charAt(i));
		}
		int sum = 0;
		for (int i = 0; i < 10; i++) {
			int p = (digits.charAt(i) - '0') * WEIGHTS[i];
			sum += p >= 10 ? p / 10 + p % 10 : p;
		}
		return (sum % 10) == (normalized.charAt(9) - '0');
	}

	private static boolean hasContextKeyword(String text, int start, int end) {
		int from = Math.max(0, start - 40);
		int to = Math.min(text.length(), end + 40);
		String window = text.substring(from, to).toLowerCase(Locale.ROOT);
		for (String keyword : CONTEXT_KEYWORDS) {
			if (window.contains(keyword)) {
				return true;
			}
		}
		return false;
	}

	private static boolean containsDigit(String s) {
		for (int i = 0; i < s.length(); i++) {
			if (Character.isDigit(s.charAt(i))) {
				return true;
			}
		}
		return false;
	}

	private static boolean isContextKeyword(String match) {
		return CONTEXT_KEYWORDS.stream()
				.anyMatch(match.toLowerCase(Locale.ROOT)::equals);
	}

	private static boolean overlapsAccepted(List<TextSpan> spans, int start, int end) {
		for (TextSpan span : spans) {
			if (start < span.end() && span.start() < end) {
				return true;
			}
		}
		return false;
	}
}
