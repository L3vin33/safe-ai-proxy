package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class IpAddressDetectorTest {

	private final IpAddressDetector detector = new IpAddressDetector();

	@Test
	void supportsIpAddressEntityType() {
		assertThat(detector.supportedType()).isEqualTo(EntityType.IP_ADDRESS);
	}

	@Test
	void returnsEmptyListForNullOrBlankText() {
		assertThat(detector.detect(null)).isEmpty();
		assertThat(detector.detect("")).isEmpty();
		assertThat(detector.detect("   ")).isEmpty();
	}

	@Test
	void detectsValidIpv4AndIpv6Addresses() {
		String text = "Hosts: 192.0.2.1, 198.51.100.42, 2001:db8::1, "
				+ "fe80::1ff:fe23:4567:890a, ::1, 2001:0db8:0000:0000:0000:0000:0000:0001.";
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly(
						"192.0.2.1",
						"198.51.100.42",
						"2001:db8::1",
						"fe80::1ff:fe23:4567:890a",
						"::1",
						"2001:0db8:0000:0000:0000:0000:0000:0001"
				);
		assertThat(spans).allSatisfy(span -> {
			assertThat(span.entityType()).isEqualTo(EntityType.IP_ADDRESS);
			assertThat(span.source()).isEqualTo(DetectionSource.DETERMINISTIC);
		});
	}

	@Test
	void detectsIpv4MappedIpv6AsSingleSpanAndPreservesPlainLabeledIpv4() {
		String text = "Mapped: ::ffff:192.0.2.1, Full: 0:0:0:0:0:ffff:198.51.100.7, IP:192.0.2.1.";
		List<TextSpan> directSpans = detector.detect(text);
		List<TextSpan> pipelineSpans = DeterministicDetectionPipeline.withDefaultDetectors()
				.detect(text, PolicyProfile.DEV_LOGS);

		assertThat(directSpans).extracting(s -> s.extractFrom(text))
				.containsExactly("::ffff:192.0.2.1", "0:0:0:0:0:ffff:198.51.100.7", "192.0.2.1");
		assertThat(pipelineSpans).extracting(s -> s.extractFrom(text))
				.containsExactly("::ffff:192.0.2.1", "0:0:0:0:0:ffff:198.51.100.7", "192.0.2.1");
	}

	@Test
	void rejectsInvalidIpv4AndPlainTimestamps() {
		String text = "Bad: 256.0.0.1, 999.1.2.3, 1.2.3, 1.2.3.4.5, Zeit: 12:30:00, Double: 2001::db8::1.";
		assertThat(detector.detect(text)).isEmpty();
	}
}
