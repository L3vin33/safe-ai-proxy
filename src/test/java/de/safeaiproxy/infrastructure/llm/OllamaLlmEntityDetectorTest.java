package de.safeaiproxy.infrastructure.llm;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.application.LlmDetectionResult;
import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.infrastructure.config.OllamaProperties;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OllamaLlmEntityDetectorTest {

	private static final String BASE_URL = "http://localhost:11434";

	@Test
	void parsesValidEntitiesAppliesProfileThresholdAndWordBoundaries() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		OllamaLlmEntityDetector detector = newDetector(builder.build(), true);

		String contentJson = """
				{
				  "entities": [
				    {"text": "Erika Beispiel", "type": "PERSON", "confidence": 0.92},
				    {"text": "Finanzamt", "type": "ORGANIZATION", "confidence": 0.65},
				    {"text": "Ina", "type": "PERSON", "confidence": 0.99},
				    {"text": "A123456789", "type": "INSURANCE_ID", "confidence": 0.95},
				    {"text": "broken", "type": "UNKNOWN_TYPE", "confidence": 0.99},
				    {"text": "missingConf", "type": "PERSON"},
				    {"text": "Berlin", "type": "LOCATION", "confidence": 0.80}
				  ]
				}
				""";
		String responseEnvelope = new ObjectMapper().valueToTree(
				java.util.Map.of("message", java.util.Map.of("content", contentJson))
		).toString();

		server.expect(requestTo(BASE_URL + "/api/chat"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess(responseEnvelope, MediaType.APPLICATION_JSON));

		String text = "Erika Beispiel beim Finanzamt Berlin, KVNR A123456789";
		LlmDetectionResult result = detector.detect(text, PolicyProfile.GDPR_STANDARD);

		server.verify();
		assertThat(result.mode()).isEqualTo(DetectionMode.HYBRID);
		assertThat(result.degraded()).isFalse();
		assertThat(result.spans()).containsExactlyInAnyOrder(
				new TextSpan(0, 14, EntityType.PERSON, DetectionSource.LLM),
				new TextSpan(30, 36, EntityType.LOCATION, DetectionSource.LLM)
		);
	}

	@Test
	void degradesGracefullyOnHttpErrorTimeoutAndInvalidJsonWithoutLoggingPlaintext() {
		String secretMarker = "SYNTHETIC_SECRET_MARKER_XYZ";
		Logger logger = (Logger) LoggerFactory.getLogger(OllamaLlmEntityDetector.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);

		try {
			// 1. HTTP 500 containing synthetic secret marker
			RestClient.Builder b1 = RestClient.builder().baseUrl(BASE_URL);
			MockRestServiceServer s1 = MockRestServiceServer.bindTo(b1).build();
			s1.expect(requestTo(BASE_URL + "/api/chat"))
					.andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body(secretMarker));
			LlmDetectionResult r1 = newDetector(b1.build(), true).detect(secretMarker, PolicyProfile.GDPR_STANDARD);
			assertThat(r1.degraded()).isTrue();
			assertThat(r1.mode()).isEqualTo(DetectionMode.DETERMINISTIC);
			s1.verify();

			// 2. Connection timeout / ResourceAccessException
			RestClient.Builder b2 = RestClient.builder().baseUrl(BASE_URL);
			MockRestServiceServer s2 = MockRestServiceServer.bindTo(b2).build();
			s2.expect(requestTo(BASE_URL + "/api/chat"))
					.andRespond(withException(new java.io.IOException("connect failed " + secretMarker)));
			LlmDetectionResult r2 = newDetector(b2.build(), true).detect(secretMarker, PolicyProfile.GDPR_STANDARD);
			assertThat(r2.degraded()).isTrue();
			s2.verify();

			// 3. Invalid top-level JSON containing secret marker
			RestClient.Builder b3 = RestClient.builder().baseUrl(BASE_URL);
			MockRestServiceServer s3 = MockRestServiceServer.bindTo(b3).build();
			s3.expect(requestTo(BASE_URL + "/api/chat"))
					.andRespond(withSuccess("{not-json " + secretMarker, MediaType.APPLICATION_JSON));
			LlmDetectionResult r3 = newDetector(b3.build(), true).detect(secretMarker, PolicyProfile.GDPR_STANDARD);
			assertThat(r3.degraded()).isTrue();
			s3.verify();

			assertThat(appender.list).isNotEmpty();
			assertThat(appender.list)
					.extracting(ILoggingEvent::getFormattedMessage)
					.allSatisfy(msg -> assertThat(msg).doesNotContain(secretMarker));
		} finally {
			logger.detachAppender(appender);
			appender.stop();
		}
	}

	@Test
	void returnsDisabledResultWithoutHttpCallWhenDisabled() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

		LlmDetectionResult result = newDetector(builder.build(), false)
				.detect("Erika Beispiel", PolicyProfile.GDPR_STANDARD);

		server.verify();
		assertThat(result.mode()).isEqualTo(DetectionMode.DETERMINISTIC);
		assertThat(result.degraded()).isFalse();
		assertThat(result.spans()).isEmpty();
	}

	private static OllamaLlmEntityDetector newDetector(RestClient restClient, boolean enabled) {
		return new OllamaLlmEntityDetector(
				restClient,
				new OllamaProperties(BASE_URL, "qwen2.5:7b", Duration.ofSeconds(2), Duration.ofSeconds(30), enabled),
				new ObjectMapper(),
				new LlmTextSpanMatcher()
		);
	}
}
