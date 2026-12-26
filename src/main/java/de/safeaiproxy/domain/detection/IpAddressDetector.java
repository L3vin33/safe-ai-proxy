package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic detector for IPv4 and IPv6 addresses ({@link EntityType#IP_ADDRESS}).
 * <p>
 * Matching and validation rules:
 * <ul>
 *   <li><b>IPv4:</b> Exactly 4 dot-separated decimal octets in {@code 0..255}. Must NOT be
 *       preceded or followed by {@code [A-Za-z0-9]} or {@code .[0-9]} (rejects {@code 256.0.0.1}
 *       and version-like {@code 1.2.3.4.5}).</li>
 *   <li><b>IPv6:</b> Full 8-group and {@code ::}-compressed hexadecimal forms (each group 1–4 hex
 *       digits). Must validate: at most one {@code ::}; total explicit groups {@code <= 8} (or
 *       {@code == 8} when no {@code ::} is present, {@code < 8} when {@code ::} is present).
 *       Must NOT match plain timestamps like {@code 12:30:00} (only 3 groups and no {@code ::}).
 *       Must NOT be preceded or followed by {@code [A-Za-z0-9:]}.</li>
 *   <li>All returned spans use {@link EntityType#IP_ADDRESS} and
 *       {@link DetectionSource#DETERMINISTIC}, ordered ascending by {@code start}.</li>
 * </ul>
 */
public final class IpAddressDetector implements EntityDetector {

	private static final Pattern IPV4_PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9.])(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})(?![A-Za-z0-9]|\\.\\d)"
	);

	private static final Pattern IPV6_MAPPED_IPV4_PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9:])((?:[0-9A-Fa-f]{0,4}:){2,6})(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})(?![A-Za-z0-9:]|\\.\\d)"
	);

	private static final Pattern IPV6_PATTERN = Pattern.compile(
			"(?<![A-Za-z0-9:])(?:[0-9A-Fa-f]{0,4}:){2,7}[0-9A-Fa-f]{0,4}(?![A-Za-z0-9:]|\\.\\d)"
	);

	@Override
	public EntityType supportedType() {
		return EntityType.IP_ADDRESS;
	}

	/**
	 * Detects IPv4 and IPv6 addresses in {@code text}.
	 *
	 * @param text input text (nullable; null or blank returns {@code List.of()})
	 * @return immutable list of {@link EntityType#IP_ADDRESS} spans with {@link DetectionSource#DETERMINISTIC}
	 */
	@Override
	public List<TextSpan> detect(String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}
		List<TextSpan> spans = new ArrayList<>();

		// Detect full IPv4-mapped IPv6 addresses first so the trailing IPv4 is not split off.
		Matcher mappedMatcher = IPV6_MAPPED_IPV4_PATTERN.matcher(text);
		while (mappedMatcher.find()) {
			String prefix = mappedMatcher.group(1);
			if (isValidIpv6PrefixForMappedIpv4(prefix) && isValidIpv4Groups(mappedMatcher, 2)) {
				spans.add(new TextSpan(
						mappedMatcher.start(), mappedMatcher.end(),
						EntityType.IP_ADDRESS, DetectionSource.DETERMINISTIC
				));
			}
		}

		Matcher ipv4Matcher = IPV4_PATTERN.matcher(text);
		while (ipv4Matcher.find()) {
			if (!overlapsAny(spans, ipv4Matcher.start(), ipv4Matcher.end()) && isValidIpv4Groups(ipv4Matcher, 1)) {
				spans.add(new TextSpan(
						ipv4Matcher.start(), ipv4Matcher.end(), EntityType.IP_ADDRESS, DetectionSource.DETERMINISTIC
				));
			}
		}

		Matcher ipv6Matcher = IPV6_PATTERN.matcher(text);
		while (ipv6Matcher.find()) {
			String candidate = ipv6Matcher.group();
			if (!overlapsAny(spans, ipv6Matcher.start(), ipv6Matcher.end()) && isValidIpv6(candidate)) {
				spans.add(new TextSpan(
						ipv6Matcher.start(), ipv6Matcher.end(), EntityType.IP_ADDRESS, DetectionSource.DETERMINISTIC
				));
			}
		}

		spans.sort(Comparator.comparingInt(TextSpan::start));
		return List.copyOf(spans);
	}

	private static boolean overlapsAny(List<TextSpan> spans, int start, int end) {
		for (TextSpan span : spans) {
			if (start < span.end() && span.start() < end) {
				return true;
			}
		}
		return false;
	}

	private static boolean isValidIpv4Groups(Matcher matcher, int firstGroupIndex) {
		for (int i = 0; i < 4; i++) {
			String octet = matcher.group(firstGroupIndex + i);
			if (octet.length() > 1 && octet.charAt(0) == '0') {
				return false;
			}
			int value = Integer.parseInt(octet);
			if (value < 0 || value > 255) {
				return false;
			}
		}
		return true;
	}

	private static boolean isValidIpv6PrefixForMappedIpv4(String prefixWithTrailingColon) {
		if (!prefixWithTrailingColon.endsWith(":") || prefixWithTrailingColon.contains(":::")) {
			return false;
		}
		String prefix = prefixWithTrailingColon.substring(0, prefixWithTrailingColon.length() - 1);
		if (prefix.equals(":")) {
			// "::" prefix (e.g. ::192.0.2.1)
			return true;
		}
		int doubleColonIndex = prefix.indexOf("::");
		if (doubleColonIndex >= 0) {
			if (prefix.indexOf("::", doubleColonIndex + 2) >= 0) {
				return false;
			}
			String left = prefix.substring(0, doubleColonIndex);
			String right = prefix.substring(doubleColonIndex + 2);
			int leftCount = countValidGroups(left);
			int rightCount = countValidGroups(right);
			if (leftCount < 0 || rightCount < 0) {
				return false;
			}
			return leftCount + rightCount < 6;
		}
		return countValidGroups(prefix) == 6;
	}

	private static boolean isValidIpv6(String candidate) {
		if (candidate.contains(":::")) {
			return false;
		}
		int doubleColonIndex = candidate.indexOf("::");
		if (doubleColonIndex >= 0) {
			if (candidate.indexOf("::", doubleColonIndex + 2) >= 0) {
				return false;
			}
			String left = candidate.substring(0, doubleColonIndex);
			String right = candidate.substring(doubleColonIndex + 2);
			int leftCount = countValidGroups(left);
			int rightCount = countValidGroups(right);
			if (leftCount < 0 || rightCount < 0) {
				return false;
			}
			return leftCount + rightCount < 8;
		}
		int count = countValidGroups(candidate);
		return count == 8;
	}

	private static int countValidGroups(String part) {
		if (part.isEmpty()) {
			return 0;
		}
		String[] groups = part.split(":", -1);
		for (String group : groups) {
			if (group.isEmpty() || group.length() > 4) {
				return -1;
			}
			for (int i = 0; i < group.length(); i++) {
				if (!isHexDigit(group.charAt(i))) {
					return -1;
				}
			}
		}
		return groups.length;
	}

	private static boolean isHexDigit(char c) {
		return (c >= '0' && c <= '9')
				|| (c >= 'a' && c <= 'f')
				|| (c >= 'A' && c <= 'F');
	}
}
