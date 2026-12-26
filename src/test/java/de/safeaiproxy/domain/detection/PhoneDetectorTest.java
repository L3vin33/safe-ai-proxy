package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneDetectorTest {

	private final PhoneDetector detector = new PhoneDetector();

	@Test
	void supportsPhoneEntityType() {
		assertThat(detector.supportedType()).isEqualTo(EntityType.PHONE);
	}

	@Test
	void returnsEmptyListForNullOrBlankText() {
		assertThat(detector.detect(null)).isEmpty();
		assertThat(detector.detect("")).isEmpty();
		assertThat(detector.detect("   ")).isEmpty();
	}

	@Test
	void detectsGermanAndInternationalPhoneFormats() {
		String text = "Büro: +49 30 1234567, Alt: 0049-89-7654321, "
				+ "Zentrale: (0211) 123456, Mobil: 0170/1234567, Kompakt: 01701234567.";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).hasSize(5);
		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly(
						"+49 30 1234567",
						"0049-89-7654321",
						"(0211) 123456",
						"0170/1234567",
						"01701234567"
				);
		assertThat(spans).allSatisfy(span -> {
			assertThat(span.entityType()).isEqualTo(EntityType.PHONE);
			assertThat(span.source()).isEqualTo(DetectionSource.DETERMINISTIC);
		});
	}

	@Test
	void rejectsDatesIpAddressesAndBareOrderNumbers() {
		String text = "Datum: 15.04.2026, ISO: 2026-04-15, Dash: 05-04-2026, Slash: 15/04/2026, "
				+ "IP: 192.0.2.1, Order 987654321, ID: 1234567890, Kurz: 030-12.";
		assertThat(detector.detect(text)).isEmpty();
	}

	@Test
	void rejectsUnformattedShortNationalNumbers() {
		assertThat(detector.detect("Code: 01234567")).isEmpty();
	}
}
