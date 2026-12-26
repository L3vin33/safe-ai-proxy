package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic detector for International Bank Account Numbers ({@link EntityType#IBAN}).
 * <p>
 * Matching and validation rules:
 * <ul>
 *   <li>Matches case-insensitive ISO-13616 candidates starting with 2 ASCII letters, 2 check
 *       digits, followed by 11 to 30 alphanumeric characters allowing single space or hyphen
 *       separators between characters/groups. Must have word boundaries (not preceded or
 *       followed by an alphanumeric character).</li>
 *   <li>Normalizes by removing spaces and hyphens and uppercasing with {@link Locale#ROOT}.</li>
 *   <li>Validates exact length against the static ISO/SEPA country table:
 *       {@code DE=22, AT=20, CH=21, FR=27, NL=18, ES=24, IT=27, BE=16, GB=22, PL=28, LU=20,
 *       IE=22, PT=25, DK=18, SE=24, NO=15, FI=18, CZ=24, SK=24, HU=28, RO=24, BG=22, HR=21,
 *       SI=19, GR=27, CY=28, MT=31, EE=20, LV=21, LT=20, LI=21, IS=26, MC=27}.
 *       Unknown country codes or wrong lengths MUST be rejected.</li>
 *   <li>Validates ISO-7064 Mod-97 checksum: move first 4 chars to the end, convert each letter
 *       {@code A..Z} to {@code 10..35}, compute {@code mod 97} incrementally
 *       ({@code rem = (rem * 10 + digit) % 97}), and accept only when {@code rem == 1}.</li>
 *   <li>Preserves exact original match bounds {@code [start, end)} in {@code text}.</li>
 * </ul>
 */
public final class IbanDetector implements EntityDetector {

	private static final Pattern PREFIX_PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9])([A-Za-z]{2})([0-9]{2})"
	);

	private static final Map<String, Integer> COUNTRY_LENGTHS = Map.ofEntries(
			Map.entry("DE", 22), Map.entry("AT", 20), Map.entry("CH", 21), Map.entry("FR", 27),
			Map.entry("NL", 18), Map.entry("ES", 24), Map.entry("IT", 27), Map.entry("BE", 16),
			Map.entry("GB", 22), Map.entry("PL", 28), Map.entry("LU", 20), Map.entry("IE", 22),
			Map.entry("PT", 25), Map.entry("DK", 18), Map.entry("SE", 24), Map.entry("NO", 15),
			Map.entry("FI", 18), Map.entry("CZ", 24), Map.entry("SK", 24), Map.entry("HU", 28),
			Map.entry("RO", 24), Map.entry("BG", 22), Map.entry("HR", 21), Map.entry("SI", 19),
			Map.entry("GR", 27), Map.entry("CY", 28), Map.entry("MT", 31), Map.entry("EE", 20),
			Map.entry("LV", 21), Map.entry("LT", 20), Map.entry("LI", 21), Map.entry("IS", 26),
			Map.entry("MC", 27)
	);

	@Override
	public EntityType supportedType() {
		return EntityType.IBAN;
	}

	/**
	 * Detects valid IBANs in {@code text}.
	 *
	 * @param text input text (nullable; null or blank returns {@code List.of()})
	 * @return immutable list of {@link EntityType#IBAN} spans with {@link DetectionSource#DETERMINISTIC}
	 */
	@Override
	public List<TextSpan> detect(String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}
		List<TextSpan> spans = new ArrayList<>();
		Matcher matcher = PREFIX_PATTERN.matcher(text);
		int searchFrom = 0;
		while (matcher.find(searchFrom)) {
			String countryCode = matcher.group(1).toUpperCase(Locale.ROOT);
			Integer expectedLength = COUNTRY_LENGTHS.get(countryCode);
			if (expectedLength == null) {
				searchFrom = matcher.end();
				continue;
			}
			int start = matcher.start();
			int end = consumeExactBban(text, matcher.end(), expectedLength - 4);
			if (end < 0) {
				searchFrom = matcher.end();
				continue;
			}
			String normalized = text.substring(start, end)
					.replace(" ", "")
					.replace("-", "")
					.toUpperCase(Locale.ROOT);
			if (normalized.length() == expectedLength && isChecksumValid(normalized)) {
				spans.add(new TextSpan(start, end, EntityType.IBAN, DetectionSource.DETERMINISTIC));
				searchFrom = end;
			} else {
				searchFrom = matcher.end();
			}
		}
		return List.copyOf(spans);
	}

	private static int consumeExactBban(String text, int offset, int remainingChars) {
		int pos = offset;
		int collected = 0;
		while (pos < text.length() && collected < remainingChars) {
			char c = text.charAt(pos);
			if (c == ' ' || c == '-') {
				if (pos + 1 >= text.length() || !isAsciiAlnum(text.charAt(pos + 1))) {
					return -1;
				}
				pos++;
				continue;
			}
			if (!isAsciiAlnum(c)) {
				return -1;
			}
			collected++;
			pos++;
		}
		if (collected != remainingChars) {
			return -1;
		}
		if (pos < text.length() && isAsciiAlnum(text.charAt(pos))) {
			return -1;
		}
		return pos;
	}

	private static boolean isAsciiAlnum(char c) {
		return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
	}

	private static boolean isChecksumValid(String normalized) {
		String rearranged = normalized.substring(4) + normalized.substring(0, 4);
		int rem = 0;
		for (char c : rearranged.toCharArray()) {
			if (c >= '0' && c <= '9') {
				rem = (rem * 10 + (c - '0')) % 97;
			} else if (c >= 'A' && c <= 'Z') {
				int val = c - 'A' + 10;
				rem = (rem * 100 + val) % 97;
			}
		}
		return rem == 1;
	}
}
