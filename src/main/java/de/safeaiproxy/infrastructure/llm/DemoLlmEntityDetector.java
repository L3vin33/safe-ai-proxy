package de.safeaiproxy.infrastructure.llm;

import de.safeaiproxy.application.LlmDetectionResult;
import de.safeaiproxy.application.LlmEntityDetector;
import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic mock {@link LlmEntityDetector} active under {@code @Profile("demo")} so full
 * hybrid workflows and CI tests run without a GPU or local Ollama instance.
 * Uses purely synthetic, PII-free pattern rules.
 */
@Component
@Profile("demo")
public final class DemoLlmEntityDetector implements LlmEntityDetector {

	private static final Pattern PERSON_PATTERN = Pattern.compile(
			"(?<![\\p{L}\\p{N}])(?:Herrn?|Frau|Dr\\.|Prof\\.)\\s+([A-ZÄÖÜ][a-zäöüß-]+(?:\\s+[A-ZÄÖÜ][a-zäöüß-]+)?)(?![\\p{L}\\p{N}])"
	);

	private static final Pattern ORGANIZATION_PATTERN = Pattern.compile(
			"(?<![\\p{L}\\p{N}])([A-ZÄÖÜ][A-Za-zÄÖÜäöüß0-9&-]+(?:\\s+[A-ZÄÖÜ][A-Za-zÄÖÜäöüß0-9&-]+){0,3}\\s+(?:GmbH|AG|KG|OHG|UG|e\\.V\\.|Klinik|Klinikum|Praxis|Versicherung))(?![\\p{L}\\p{N}])"
	);

	private static final Pattern POSTAL_LOCATION_PATTERN = Pattern.compile(
			"(?<![\\p{L}\\p{N}])\\d{5}\\s+([A-ZÄÖÜ][a-zäöüß-]+)(?![\\p{L}\\p{N}])"
	);

	private static final Pattern KNOWN_LOCATION_PATTERN = Pattern.compile(
			"(?<![\\p{L}\\p{N}])(Musterstadt|Beispielhausen|Beispielstadt|Testdorf|Berlin|München|Hamburg|Köln|Frankfurt|Stuttgart|Düsseldorf|Leipzig)(?![\\p{L}\\p{N}])"
	);

	@Override
	public LlmDetectionResult detect(String text, PolicyProfile policyProfile) {
		if (text == null || text.isBlank() || policyProfile == null) {
			return LlmDetectionResult.demo(List.of());
		}

		List<TextSpan> spans = new ArrayList<>();
		if (policyProfile.supports(EntityType.PERSON)) {
			collectGroupMatches(text, PERSON_PATTERN, 1, EntityType.PERSON, spans);
		}
		if (policyProfile.supports(EntityType.ORGANIZATION)) {
			collectGroupMatches(text, ORGANIZATION_PATTERN, 1, EntityType.ORGANIZATION, spans);
		}
		if (policyProfile.supports(EntityType.LOCATION)) {
			collectGroupMatches(text, POSTAL_LOCATION_PATTERN, 1, EntityType.LOCATION, spans);
			collectGroupMatches(text, KNOWN_LOCATION_PATTERN, 1, EntityType.LOCATION, spans);
		}
		return LlmDetectionResult.demo(spans);
	}

	private static void collectGroupMatches(
			String text,
			Pattern pattern,
			int group,
			EntityType entityType,
			List<TextSpan> target
	) {
		Matcher matcher = pattern.matcher(text);
		while (matcher.find()) {
			int start = matcher.start(group);
			int end = matcher.end(group);
			if (start >= 0 && end > start && end <= text.length()) {
				target.add(new TextSpan(start, end, entityType, DetectionSource.LLM));
			}
		}
	}
}
