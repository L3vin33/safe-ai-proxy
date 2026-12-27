package de.safeaiproxy.application;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProxySessionTest {

	@Test
	void omitsPlaintextPseudonymizedTextAndMappingsFromToString() {
		String secretOriginal = "SYNTHETIC_PLAINTEXT_MARKER_42";
		String secretPseudo = "SYNTHETIC_PSEUDO_MARKER_99";
		UUID id = UUID.randomUUID();
		Instant now = Instant.parse("2026-12-27T15:00:00Z");

		ProxySession session = new ProxySession(
				id,
				"Message containing " + secretOriginal,
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.HYBRID,
				false,
				List.of(new TextSpan(19, 19 + secretOriginal.length(), EntityType.PERSON, DetectionSource.LLM)),
				List.of(new TextSpan(19, 19 + secretOriginal.length(), EntityType.PERSON, DetectionSource.LLM)),
				secretPseudo,
				Map.of("[PERSON_1]", secretOriginal),
				Map.of(EntityType.PERSON, 1),
				now,
				42L,
				2
		);

		String formatted = session.toString();
		assertThat(formatted)
				.contains(id.toString())
				.contains("auditRecordId=42")
				.contains("manualAddedCount=2")
				.contains("detectedSpanCount=1")
				.contains("activeSpanCount=1")
				.contains("placeholderCount=1")
				.doesNotContain(secretOriginal)
				.doesNotContain(secretPseudo)
				.doesNotContain("[PERSON_1]");
	}

	@Test
	void makesDefensiveUnmodifiableCopiesAndHandlesNullCollections() {
		List<TextSpan> spans = new ArrayList<>();
		Map<String, String> mapping = new HashMap<>();
		mapping.put("[PERSON_1]", "Erika Beispiel");

		ProxySession session = new ProxySession(
				UUID.randomUUID(),
				"Erika Beispiel",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DEMO,
				false,
				spans,
				null,
				null,
				mapping,
				null,
				Instant.EPOCH,
				null,
				0
		);

		spans.add(new TextSpan(0, 5, EntityType.PERSON, DetectionSource.LLM));
		mapping.put("[EMAIL_1]", "erika@example.org");

		assertThat(session.detectedSpans()).isEmpty();
		assertThat(session.activeSpans()).isEmpty();
		assertThat(session.placeholderToOriginal()).containsExactly(Map.entry("[PERSON_1]", "Erika Beispiel"));
		assertThat(session.entityCounts()).isEmpty();
		assertThatThrownBy(() -> session.placeholderToOriginal().put("[PHONE_1]", "01234567"))
				.isInstanceOf(UnsupportedOperationException.class);
	}
}
