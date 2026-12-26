package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class IbanDetectorTest {

	// Synthetic zero-account IBANs with mathematically valid ISO-7064 Mod-97 check digits.
	private static final String VALID_DE_GROUPED = "DE36 0000 0000 0000 0000 00";
	private static final String VALID_DE_COMPACT = "DE36000000000000000000";
	private static final String VALID_AT_LOWERCASE = "at18-0000-0000-0000-0000";
	private static final String VALID_CH_GROUPED = "CH36 0000 0000 0000 0000 0";
	private static final String INVALID_DE_CHECKSUM = "DE37 0000 0000 0000 0000 00";
	private static final String INVALID_DE_LENGTH = "DE36 0000 0000 0000 0000";
	private static final String UNKNOWN_COUNTRY_VALID_MOD97 = "XX90 0000 0000 0000 0000 00";

	private final IbanDetector detector = new IbanDetector();

	@Test
	void supportsIbanEntityType() {
		assertThat(detector.supportedType()).isEqualTo(EntityType.IBAN);
	}

	@Test
	void returnsEmptyListForNullOrBlankText() {
		assertThat(detector.detect(null)).isEmpty();
		assertThat(detector.detect("")).isEmpty();
		assertThat(detector.detect("   ")).isEmpty();
	}

	@Test
	void detectsGroupedCompactAndLowercaseSyntheticIbans() {
		String text = "DE1: " + VALID_DE_GROUPED + ", DE2: " + VALID_DE_COMPACT
				+ ", AT: " + VALID_AT_LOWERCASE + ", CH: " + VALID_CH_GROUPED + ".";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).hasSize(4);
		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly(VALID_DE_GROUPED, VALID_DE_COMPACT, VALID_AT_LOWERCASE, VALID_CH_GROUPED);
		assertThat(spans).allSatisfy(span -> {
			assertThat(span.entityType()).isEqualTo(EntityType.IBAN);
			assertThat(span.source()).isEqualTo(DetectionSource.DETERMINISTIC);
		});
	}

	@Test
	void rejectsInvalidChecksumWrongCountryLengthAndUnknownCountryCode() {
		String text = "Falsch: " + INVALID_DE_CHECKSUM
				+ " | Kurz: " + INVALID_DE_LENGTH
				+ " | Land: " + UNKNOWN_COUNTRY_VALID_MOD97 + ".";
		assertThat(detector.detect(text)).isEmpty();
	}

	@Test
	void rejectsIbanEmbeddedInAlphanumericToken() {
		String text = "REF" + VALID_DE_COMPACT + "X";
		assertThat(detector.detect(text)).isEmpty();
	}

	@Test
	void detectsIbanFollowedByProseWordsWithoutGreedyOverflow() {
		String text = "Die IBAN " + VALID_DE_GROUPED + " und das Konto " + VALID_AT_LOWERCASE + " wurden geprüft.";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly(VALID_DE_GROUPED, VALID_AT_LOWERCASE);
	}
}
