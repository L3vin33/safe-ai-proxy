package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InsuranceIdDetectorTest {

	private final InsuranceIdDetector detector = new InsuranceIdDetector();

	@Test
	void supportsInsuranceIdEntityType() {
		assertThat(detector.supportedType()).isEqualTo(EntityType.INSURANCE_ID);
	}

	@Test
	void returnsEmptyListForNullOrBlankText() {
		assertThat(detector.detect(null)).isEmpty();
		assertThat(detector.detect("")).isEmpty();
		assertThat(detector.detect("   ")).isEmpty();
	}

	@Test
	void detectsValidMod10KvnrWithoutContextKeyword() {
		// A123456780: A=01 -> [0,1,1,2,3,4,5,6,7,8]*[1,2,...] -> digit sum 40 -> 40%10 = 0 (valid).
		String text = "Nummer A123456780 und getrennt A 12345-6780 im Text.";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).hasSize(2);
		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly("A123456780", "A 12345-6780");
		assertThat(spans).allSatisfy(span -> {
			assertThat(span.entityType()).isEqualTo(EntityType.INSURANCE_ID);
			assertThat(span.source()).isEqualTo(DetectionSource.DETERMINISTIC);
		});
	}

	@Test
	void rejectsInvalidCheckDigitKvnrWithoutContextKeyword() {
		String text = "Artikelnummer A123456789 oder Sendung B123456781.";
		assertThat(detector.detect(text)).isEmpty();
	}

	@Test
	void detectsStructuralKvnrAndAlphanumericIdWithContextKeyword() {
		String text = "KVNR: A123456789 liegt vor. Krankenkasse Vers.-Nr. PK987654AB geprüft.";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly("A123456789", "PK987654AB");
	}
}
