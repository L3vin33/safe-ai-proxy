package de.safeaiproxy.domain.engine;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PseudonymizerTest {

	private final Pseudonymizer pseudonymizer = new Pseudonymizer();

	@Test
	void normalizesPerEntityTypeAndKeepsFirstOriginalCanonical() {
		String text = "Anna  Muster traf anna muster; IBAN DE36 0000 0000 0000 0000 00 und de36-0000-0000-0000-0000-00.";
		List<TextSpan> spans = List.of(
				span(text, "Anna  Muster", EntityType.PERSON),
				span(text, "anna muster", EntityType.PERSON),
				span(text, "DE36 0000 0000 0000 0000 00", EntityType.IBAN),
				span(text, "de36-0000-0000-0000-0000-00", EntityType.IBAN)
		);

		PseudonymizationResult result = pseudonymizer.pseudonymize(text, spans);

		assertThat(result.pseudonymizedText())
				.isEqualTo("[PERSON_1] traf [PERSON_1]; IBAN [IBAN_1] und [IBAN_1].");
		assertThat(result.placeholderToOriginal())
				.containsEntry("[PERSON_1]", "Anna  Muster")
				.containsEntry("[IBAN_1]", "DE36 0000 0000 0000 0000 00");
		assertThat(result.entityCounts())
				.containsEntry(EntityType.PERSON, 1)
				.containsEntry(EntityType.IBAN, 1);
	}

	@Test
	void treatsSecretNormalizationAsStrictlyCaseSensitive() {
		String text = "A=AbCdEfGh B=abcdefgh";
		List<TextSpan> spans = List.of(
				new TextSpan(2, 10, EntityType.SECRET, DetectionSource.DETERMINISTIC),
				new TextSpan(13, 21, EntityType.SECRET, DetectionSource.DETERMINISTIC)
		);

		PseudonymizationResult result = pseudonymizer.pseudonymize(text, spans);

		assertThat(result.pseudonymizedText()).isEqualTo("A=[SECRET_1] B=[SECRET_2]");
		assertThat(result.placeholderToOriginal())
				.containsEntry("[SECRET_1]", "AbCdEfGh")
				.containsEntry("[SECRET_2]", "abcdefgh");
		assertThat(result.entityCounts()).containsEntry(EntityType.SECRET, 2);
	}

	@Test
	void keysPlaceholdersByEntityTypeAndNormalizedValue() {
		String text = "Berlin ist Ort; Berlin als Name.";
		int first = text.indexOf("Berlin");
		int second = text.indexOf("Berlin", first + 1);
		List<TextSpan> spans = List.of(
				new TextSpan(first, first + 6, EntityType.LOCATION, DetectionSource.LLM),
				new TextSpan(second, second + 6, EntityType.PERSON, DetectionSource.MANUAL)
		);

		PseudonymizationResult result = pseudonymizer.pseudonymize(text, spans);

		assertThat(result.pseudonymizedText()).isEqualTo("[LOCATION_1] ist Ort; [PERSON_1] als Name.");
		assertThat(result.placeholderToOriginal()).hasSize(2);
	}

	@Test
	void skipsLiteralPlaceholdersPresentInInputTextForCollisionProtection() {
		String text = "Literal [PERSON_1] und Name Max.";
		TextSpan maxSpan = span(text, "Max", EntityType.PERSON);

		PseudonymizationResult result = pseudonymizer.pseudonymize(text, List.of(maxSpan));

		assertThat(result.pseudonymizedText()).isEqualTo("Literal [PERSON_1] und Name [PERSON_2].");
		assertThat(result.placeholderToOriginal()).containsOnlyKeys("[PERSON_2]");
		assertThat(result.placeholderToOriginal().get("[PERSON_2]")).isEqualTo("Max");
	}

	@Test
	void reusesExistingSessionMappingAcrossTurns() {
		String text = "Rückfrage zu max muster und Erika.";
		List<TextSpan> spans = List.of(
				span(text, "max muster", EntityType.PERSON),
				span(text, "Erika", EntityType.PERSON)
		);

		PseudonymizationResult result = pseudonymizer.pseudonymize(
				text, spans, Map.of("[PERSON_1]", "Max Muster")
		);

		assertThat(result.pseudonymizedText()).isEqualTo("Rückfrage zu [PERSON_1] und [PERSON_2].");
		assertThat(result.placeholderToOriginal())
				.containsEntry("[PERSON_1]", "Max Muster")
				.containsEntry("[PERSON_2]", "Erika");
		assertThat(result.entityCounts()).containsEntry(EntityType.PERSON, 2);
	}

	@Test
	void ignoresOverflowPlaceholderIndicesInTextAndExistingMapping() {
		String text = "Literal [PERSON_99999999999] und Name Max.";
		TextSpan maxSpan = span(text, "Max", EntityType.PERSON);
		Map<String, String> existing = Map.of("[PERSON_99999999999]", "Ignored Overflow");

		PseudonymizationResult result = pseudonymizer.pseudonymize(text, List.of(maxSpan), existing);

		assertThat(result.pseudonymizedText()).isEqualTo("Literal [PERSON_99999999999] und Name [PERSON_1].");
		assertThat(result.placeholderToOriginal())
				.containsEntry("[PERSON_1]", "Max")
				.containsEntry("[PERSON_99999999999]", "Ignored Overflow");
		assertThat(result.entityCounts()).containsEntry(EntityType.PERSON, 1);
	}

	@Test
	void normalizesUnicodeAndLineBreakWhitespaceForIbanAndPhone() {
		String iban1 = "DE36 0000 0000 0000 0000 00";
		String iban2 = "DE36\u00A00000\n0000\r\n0000 0000 00";
		String phone1 = "+49 30 1234567";
		String phone2 = "+49\u00A030\n1234567";
		String text = iban1 + " | " + iban2 + " | " + phone1 + " | " + phone2;
		List<TextSpan> spans = List.of(
				span(text, iban1, EntityType.IBAN),
				span(text, iban2, EntityType.IBAN),
				span(text, phone1, EntityType.PHONE),
				span(text, phone2, EntityType.PHONE)
		);

		PseudonymizationResult result = pseudonymizer.pseudonymize(text, spans);

		assertThat(result.pseudonymizedText()).isEqualTo("[IBAN_1] | [IBAN_1] | [PHONE_1] | [PHONE_1]");
		assertThat(result.entityCounts())
				.containsEntry(EntityType.IBAN, 1)
				.containsEntry(EntityType.PHONE, 1);
	}

	@Test
	void rejectsOverlappingOrOutOfBoundsSpans() {
		String text = "Hallo Welt";
		TextSpan s1 = new TextSpan(0, 6, EntityType.PERSON, DetectionSource.MANUAL);
		TextSpan s2 = new TextSpan(5, 10, EntityType.LOCATION, DetectionSource.LLM);
		TextSpan outOfBounds = new TextSpan(0, 20, EntityType.PERSON, DetectionSource.MANUAL);

		assertThatThrownBy(() -> pseudonymizer.pseudonymize(text, List.of(s1, s2)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> pseudonymizer.pseudonymize(text, List.of(outOfBounds)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void toStringOmitsPlaintextPseudonymsAndMappings() {
		String text = "Kunde Max Sonderfall";
		PseudonymizationResult result = pseudonymizer.pseudonymize(
				text,
				List.of(span(text, "Max Sonderfall", EntityType.PERSON))
		);

		assertThat(result.toString())
				.contains("placeholderCount=1")
				.doesNotContain("Max Sonderfall")
				.doesNotContain("Sonderfall")
				.doesNotContain("[PERSON_1]");
	}

	private static TextSpan span(String text, String value, EntityType type) {
		int start = text.indexOf(value);
		return new TextSpan(start, start + value.length(), type, DetectionSource.DETERMINISTIC);
	}
}
