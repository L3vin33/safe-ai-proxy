package de.safeaiproxy.domain.engine;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RehydratorTest {

	private final Rehydrator rehydrator = new Rehydrator();

	@Test
	void restoresKnownPlaceholdersInSinglePassWithoutPlaceholderInjection() {
		Map<String, String> mapping = Map.of(
				"[PERSON_1]", "Alice [PERSON_2]",
				"[PERSON_2]", "SECRET_VALUE",
				"[SECRET_1]", "a$1\\b"
		);
		String response = "Hallo [PERSON_1], Token=[SECRET_1], erneut [PERSON_1].";

		RehydrationResult result = rehydrator.rehydrate(response, mapping);

		assertThat(result.rehydratedText())
				.isEqualTo("Hallo Alice [PERSON_2], Token=a$1\\b, erneut Alice [PERSON_2].");
		assertThat(result.replacedCount()).isEqualTo(3);
		assertThat(result.unknownPlaceholders()).isEmpty();
	}

	@Test
	void collectsUnknownValidEntityPlaceholdersDeduplicatedInAppearanceOrder() {
		String response = "Siehe [PERSON_99], [EMAIL_2], [PERSON_99] sowie [INFO], [0], [TODO_1], [PERSON_0].";
		RehydrationResult result = rehydrator.rehydrate(response, Map.of());

		assertThat(result.rehydratedText()).isEqualTo(response);
		assertThat(result.replacedCount()).isZero();
		assertThat(result.unknownPlaceholders()).containsExactly("[PERSON_99]", "[EMAIL_2]");
		assertThatThrownBy(() -> result.unknownPlaceholders().add("[IBAN_1]"))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void toStringOmitsRehydratedTextAndPlaceholderTokens() {
		RehydrationResult result = rehydrator.rehydrate(
				"Antwort für [PERSON_1] und [EMAIL_99]",
				Map.of("[PERSON_1]", "Clara Sonderfall")
		);

		assertThat(result.toString())
				.contains("replacedCount=1")
				.contains("unknownPlaceholderCount=1")
				.doesNotContain("Clara Sonderfall")
				.doesNotContain("[PERSON_1]")
				.doesNotContain("[EMAIL_99]");
	}

	@Test
	void rejectsNullInputs() {
		assertThatThrownBy(() -> rehydrator.rehydrate(null, Map.of()))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> rehydrator.rehydrate("ok", null))
				.isInstanceOf(NullPointerException.class);
	}
}
