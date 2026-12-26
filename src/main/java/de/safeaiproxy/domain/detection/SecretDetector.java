package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic detector for credentials, tokens, and private keys ({@link EntityType#SECRET}).
 * <p>
 * Covers 4 complementary pattern groups (no entropy heuristic):
 * <ol>
 *   <li><b>Provider tokens &amp; JWT (full token span):</b>
 *       OpenAI ({@code sk-proj-...}, {@code sk-...}), GitHub ({@code ghp_...}, {@code gho_...},
 *       {@code ghs_...}, {@code github_pat_...}), AWS access key ({@code AKIA[0-9A-Z]{16}}),
 *       Google API key ({@code AIza[0-9A-Za-z\-_]{35}}), Slack ({@code xox[baprs]-...}),
 *       and JWT ({@code eyJ... . eyJ... . ...}).</li>
 *   <li><b>Bearer authorization header (value-only span):</b>
 *       {@code Authorization: Bearer <token>} (case-insensitive) where {@code <token>} has
 *       at least 16 non-whitespace characters. Only {@code <token>} is emitted as a span.</li>
 *   <li><b>Key-value secrets (value-only span):</b>
 *       Keys {@code api_key}, {@code apikey}, {@code api-key}, {@code secret}, {@code access_token},
 *       {@code auth_token}, {@code password}, {@code passwd}, {@code private_key} followed by
 *       {@code =} or {@code :}, optional whitespace and optional matching quote, and a value of
 *       at least 8 non-whitespace, non-quote characters. Only the value (without quotes) is emitted.</li>
 *   <li><b>PEM private key blocks (full block span):</b>
 *       From {@code BEGIN ... PRIVATE KEY} header line through matching
 *       {@code END ... PRIVATE KEY} footer line.</li>
 * </ol>
 * Returned spans are sorted ascending by {@code start}. Overlapping raw matches (e.g. a provider
 * token that also appears as a key-value value) are tolerated here or deduplicated cleanly by
 * keeping exact non-identical spans for downstream {@code SpanMerger} resolution.
 */
public final class SecretDetector implements EntityDetector {

	private static final Pattern PROVIDER_TOKENS = Pattern.compile(
			"(?<![A-Za-z0-9_-])(?:sk-(?:proj-)?[A-Za-z0-9_-]{20,}"
					+ "|(?:ghp|gho|ghs)_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{22,}"
					+ "|AKIA[0-9A-Z]{16}"
					+ "|AIza[0-9A-Za-z\\-_]{35}"
					+ "|xox[baprs]-[A-Za-z0-9-]{10,}"
					+ "|eyJ[A-Za-z0-9_-]+\\.eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+)"
			+ "(?![A-Za-z0-9_-])");

	private static final Pattern BEARER_HEADER = Pattern.compile(
			"(?i)authorization\\s*:\\s*bearer\\s+([^\\s\"'`;,]{16,})");

	private static final Pattern KEY_VALUE = Pattern.compile(
			"(?i)\\b(?:api_key|apikey|api-key|secret|access_token|auth_token|password|passwd|private_key)"
					+ "\\s*[:=]\\s*([\"']?)([^\\s\"'`;,]{8,})\\1");

	private static final Pattern PEM_KEY_BLOCK = Pattern.compile(
			"-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----");

	@Override
	public EntityType supportedType() {
		return EntityType.SECRET;
	}

	/**
	 * Detects secrets in {@code text}.
	 *
	 * @param text input text (nullable; null or blank returns {@code List.of()})
	 * @return immutable list of {@link EntityType#SECRET} spans with {@link DetectionSource#DETERMINISTIC}
	 */
	@Override
	public List<TextSpan> detect(String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}

		List<TextSpan> spans = new ArrayList<>();
		collectGroupMatches(spans, text, PROVIDER_TOKENS, 0);
		collectGroupMatches(spans, text, PEM_KEY_BLOCK, 0);
		collectGroupMatches(spans, text, BEARER_HEADER, 1);
		collectGroupMatches(spans, text, KEY_VALUE, 2);

		Set<String> seen = new java.util.HashSet<>();
		List<TextSpan> deduplicated = new ArrayList<>();
		for (TextSpan span : spans) {
			String key = span.start() + "-" + span.end();
			if (seen.add(key)) {
				deduplicated.add(span);
			}
		}
		deduplicated.sort(Comparator.comparingInt(TextSpan::start));

		return List.copyOf(deduplicated);
	}

	private static void collectGroupMatches(List<TextSpan> out, String text, Pattern pattern, int group) {
		Matcher matcher = pattern.matcher(text);
		while (matcher.find()) {
			out.add(new TextSpan(matcher.start(group), matcher.end(group),
					EntityType.SECRET, DetectionSource.DETERMINISTIC));
		}
	}
}
