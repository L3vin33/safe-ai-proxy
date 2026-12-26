package de.safeaiproxy.domain.detection;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SecretDetectorTest {

	private final SecretDetector detector = new SecretDetector();

	@Test
	void supportsSecretEntityType() {
		assertThat(detector.supportedType()).isEqualTo(EntityType.SECRET);
	}

	@Test
	void returnsEmptyListForNullOrBlankText() {
		assertThat(detector.detect(null)).isEmpty();
		assertThat(detector.detect("")).isEmpty();
		assertThat(detector.detect("   ")).isEmpty();
	}

	@Test
	void detectsDynamicallyAssembledProviderTokensAndJwt() {
		// Dynamically assembled so no literal secret-shaped string triggers Push Protection.
		String openAi = "sk-" + "proj-" + "x".repeat(32);
		String gitHub = "ghp_" + "A".repeat(36);
		String aws = "AKIA" + "0".repeat(16);
		String google = "AIza" + "B".repeat(35);
		String slack = "xoxb-" + "1234567890" + "-" + "C".repeat(24);
		String jwt = "eyJ" + "hbGciOiJIUzI1NiJ9" + "." + "eyJ" + "zdWIiOiJ0ZXN0In0" + "." + "sig" + "D".repeat(16);

		String text = String.join(" ", "Tokens:", openAi, gitHub, aws, google, slack, jwt);
		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly(openAi, gitHub, aws, google, slack, jwt);
		assertThat(spans).allSatisfy(span -> {
			assertThat(span.entityType()).isEqualTo(EntityType.SECRET);
			assertThat(span.source()).isEqualTo(DetectionSource.DETERMINISTIC);
		});
	}

	@Test
	void emitsOnlyValueForBearerHeaderAndKeyValuePatterns() {
		String bearerToken = "tok" + "E".repeat(20);
		String apiKeyVal = "val" + "F".repeat(12);
		String passwordVal = "pass" + "G".repeat(10);
		String text = "Authorization: Bearer " + bearerToken
				+ "\napi_key=\"" + apiKeyVal + "\""
				+ "\npassword: " + passwordVal;

		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).extracting(s -> s.extractFrom(text))
				.containsExactly(bearerToken, apiKeyVal, passwordVal);
	}

	@Test
	void detectsDynamicallyAssembledPemPrivateKeyBlock() {
		String pemHeader = "-----BEGIN " + "RSA PRIVATE KEY-----";
		String pemFooter = "-----END " + "RSA PRIVATE KEY-----";
		String pemBlock = pemHeader + "\n" + "MIIE" + "Z".repeat(24) + "\n" + pemFooter;
		String text = "Key start:\n" + pemBlock + "\nDone.";

		List<TextSpan> spans = detector.detect(text);

		assertThat(spans).hasSize(1);
		assertThat(spans.getFirst().extractFrom(text)).isEqualTo(pemBlock);
	}

	@Test
	void rejectsShortKeyValueAndPlainProse() {
		String text = "password=short api_key: 12345 Authorization: Bearer tiny Normaler Text ohne Geheimnis.";
		assertThat(detector.detect(text)).isEmpty();
	}
}
