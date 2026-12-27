package de.safeaiproxy.infrastructure.llm;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LlmTextSpanMatcherTest {

	private final LlmTextSpanMatcher matcher = new LlmTextSpanMatcher();

	@Test
	void rejectsMidWordMatchesLikeInaInsideFinanzamt() {
		assertThat(matcher.findAllMatches("Das Finanzamt prüft den Bescheid.", "Ina", EntityType.PERSON))
				.isEmpty();
		assertThat(matcher.findAllMatches("Das Finanzamt prüft.", "ina", EntityType.PERSON))
				.isEmpty();
	}

	@Test
	void matchesAllValidOccurrencesWithUnicodeWordBoundaries() {
		String text = "Herr Müller, Frau Özgür und Herr Müller trafen sich.";
		List<TextSpan> mueller = matcher.findAllMatches(text, "Müller", EntityType.PERSON);
		List<TextSpan> oezguer = matcher.findAllMatches(text, "Özgür", EntityType.PERSON);

		assertThat(mueller).containsExactly(
				new TextSpan(5, 11, EntityType.PERSON, DetectionSource.LLM),
				new TextSpan(33, 39, EntityType.PERSON, DetectionSource.LLM)
		);
		assertThat(oezguer).containsExactly(
				new TextSpan(18, 23, EntityType.PERSON, DetectionSource.LLM)
		);
	}

	@Test
	void rejectsShortBlankAndNullFragments() {
		assertThat(matcher.findAllMatches("Ein Text mit A.", "A", EntityType.PERSON)).isEmpty();
		assertThat(matcher.findAllMatches("Ein Text", "  ", EntityType.PERSON)).isEmpty();
		assertThat(matcher.findAllMatches("Ein Text", null, EntityType.PERSON)).isEmpty();
		assertThat(matcher.findAllMatches(null, "Text", EntityType.PERSON)).isEmpty();
		assertThat(matcher.findAllMatches("Ein Text", "Text", null)).isEmpty();
	}

	@Test
	void trimsFragmentsAndFindsExactSpanAfterSkippedMidWordOccurrence() {
		String text = "Anabasis und Ana.";
		List<TextSpan> matches = matcher.findAllMatches(text, " Ana ", EntityType.PERSON);

		assertThat(matches).containsExactly(
				new TextSpan(13, 16, EntityType.PERSON, DetectionSource.LLM)
		);
	}
}
