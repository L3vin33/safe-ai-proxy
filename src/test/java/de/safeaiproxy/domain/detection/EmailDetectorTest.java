package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EmailDetectorTest {

	private final EmailDetector detector = new EmailDetector();

	@Test
	void supportsEmailEntityType() {
		assertThat(detector.supportedType()).isEqualTo(EntityType.EMAIL);
	}

	@Test
	void returnsEmptyListForNullOrBlankText() {
		assertThat(detector.detect(null)).isEmpty();
		assertThat(detector.detect("")).isEmpty();
		assertThat(detector.detect("   \t\n")).isEmpty();
	}

	@Test
	void detectsStandardPlusTaggedAndSubdomainEmailsWithoutTrailingPunctuation() {
		String text = "Kontakt: max.muster@example.org, dev+tag@sub.example.com; (info@example.de).";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).hasSize(3);
		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly("max.muster@example.org", "dev+tag@sub.example.com", "info@example.de");
		assertThat(spans).allSatisfy(span -> {
			assertThat(span.entityType()).isEqualTo(EntityType.EMAIL);
			assertThat(span.source()).isEqualTo(DetectionSource.DETERMINISTIC);
		});
	}

	@Test
	void detectsEmailWithTrailingDotExcludedAtEndOfText() {
		String text = "Mail senden an alice@example.org.";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).hasSize(1);
		assertThat(spans.getFirst().extractFrom(text)).isEqualTo("alice@example.org");
	}

	@Test
	void rejectsHandlesIncompleteDomainsAndMalformedAddresses() {
		String text = "Bitte @admin oder a@b oder foo@.example.org oder foo@example..org prüfen.";
		assertThat(detector.detect(text)).isEmpty();
	}

	@Test
	void rejectsSingleLetterTldAndConsecutiveDotsInLocalPart() {
		String text = "Ungültig: user@example.a und test@example.c sowie first..last@example.org.";
		assertThat(detector.detect(text)).isEmpty();
	}
}
