package de.safeaiproxy.infrastructure.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.safeaiproxy.application.LlmDetectionResult;
import de.safeaiproxy.application.LlmEntityDetector;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.infrastructure.config.OllamaProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Local Ollama REST adapter implementing {@link LlmEntityDetector} for the default ({@code !demo}) profile.
 * Degrades gracefully on timeouts, HTTP errors, or malformed JSON.
 * Never logs plaintext input, prompts, response bodies, or exception messages.
 */
@Component
@Profile("!demo")
public final class OllamaLlmEntityDetector implements LlmEntityDetector {

	private static final Logger log = LoggerFactory.getLogger(OllamaLlmEntityDetector.class);

	private final RestClient restClient;
	private final OllamaProperties properties;
	private final ObjectMapper objectMapper;
	private final LlmTextSpanMatcher spanMatcher;

	public OllamaLlmEntityDetector(
			RestClient ollamaRestClient,
			OllamaProperties properties,
			ObjectMapper objectMapper,
			LlmTextSpanMatcher spanMatcher
	) {
		this.restClient = Objects.requireNonNull(ollamaRestClient, "ollamaRestClient must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
		this.spanMatcher = Objects.requireNonNull(spanMatcher, "spanMatcher must not be null");
	}

	@Override
	public LlmDetectionResult detect(String text, PolicyProfile policyProfile) {
		if (!properties.enabled()) {
			return LlmDetectionResult.disabled();
		}
		if (text == null || text.isBlank() || policyProfile == null) {
			return LlmDetectionResult.hybrid(List.of());
		}

		try {
			String rawBody = restClient.post()
					.uri("/api/chat")
					.contentType(MediaType.APPLICATION_JSON)
					.body(buildRequestPayload(text, policyProfile))
					.retrieve()
					.body(String.class);

			if (rawBody == null || rawBody.isBlank()) {
				log.warn("Ollama detection returned empty response body; falling back to deterministic detection");
				return LlmDetectionResult.degradedFallback();
			}

			List<TextSpan> spans = parseEntities(rawBody, text, policyProfile);
			if (spans == null) {
				log.warn("Ollama detection returned invalid JSON schema; falling back to deterministic detection");
				return LlmDetectionResult.degradedFallback();
			}
			return LlmDetectionResult.hybrid(spans);
		} catch (RestClientResponseException ex) {
			log.warn("Ollama detection failed with HTTP status {}; falling back to deterministic detection",
					ex.getStatusCode().value());
			return LlmDetectionResult.degradedFallback();
		} catch (RuntimeException ex) {
			log.warn("Ollama detection unavailable ({}); falling back to deterministic detection",
					ex.getClass().getSimpleName());
			return LlmDetectionResult.degradedFallback();
		}
	}

	private Map<String, Object> buildRequestPayload(String text, PolicyProfile policyProfile) {
		String allowedTypes = policyProfile.enabledTypes().stream()
				.map(Enum::name)
				.sorted()
				.collect(Collectors.joining(", "));

		String systemPrompt = "You are a strict PII entity extraction service. "
				+ "Return ONLY a JSON object with shape "
				+ "{\"entities\":[{\"text\":\"exact substring\",\"type\":\"TYPE\",\"confidence\":0.95}]}. "
				+ "Allowed types: " + allowedTypes + ". "
				+ "Copy entity text verbatim from the input. Do not invent entities.";

		return Map.of(
				"model", properties.model(),
				"stream", false,
				"format", "json",
				"options", Map.of("temperature", 0.0),
				"messages", List.of(
						Map.of("role", "system", "content", systemPrompt),
						Map.of("role", "user", "content", text)
				)
		);
	}

	private List<TextSpan> parseEntities(String rawBody, String originalText, PolicyProfile policyProfile) {
		try {
			JsonNode envelope = objectMapper.readTree(rawBody);
			JsonNode contentNode = envelope.path("message").path("content");
			if (!contentNode.isTextual()) {
				return null;
			}
			JsonNode payload = objectMapper.readTree(contentNode.asText());
			JsonNode entitiesNode = payload.path("entities");
			if (!entitiesNode.isArray()) {
				return null;
			}

			double minConfidence = policyProfile.minLlmConfidence();
			List<TextSpan> spans = new ArrayList<>();
			for (JsonNode item : entitiesNode) {
				parseSingleItem(item, originalText, policyProfile, minConfidence, spans);
			}
			return spans;
		} catch (Exception ex) {
			// Intentionally omit ex.getMessage() because parser errors may embed input snippets.
			log.warn("Ollama JSON parsing failed ({}); falling back to deterministic detection",
					ex.getClass().getSimpleName());
			return null;
		}
	}

	private void parseSingleItem(
			JsonNode item,
			String originalText,
			PolicyProfile policyProfile,
			double minConfidence,
			List<TextSpan> target
	) {
		if (item == null || !item.isObject()) {
			return;
		}
		JsonNode textNode = item.get("text");
		JsonNode typeNode = item.get("type");
		JsonNode confidenceNode = item.get("confidence");
		if (textNode == null || !textNode.isTextual()
				|| typeNode == null || !typeNode.isTextual()
				|| confidenceNode == null || !confidenceNode.isNumber()) {
			return;
		}

		double confidence = confidenceNode.asDouble();
		if (Double.isNaN(confidence) || confidence < 0.0 || confidence > 1.0 || confidence < minConfidence) {
			return;
		}

		EntityType entityType = parseEntityType(typeNode.asText());
		if (entityType == null || !policyProfile.supports(entityType)) {
			return;
		}

		target.addAll(spanMatcher.findAllMatches(originalText, textNode.asText(), entityType));
	}

	private static EntityType parseEntityType(String rawType) {
		if (rawType == null || rawType.isBlank()) {
			return null;
		}
		try {
			return EntityType.valueOf(rawType.trim().toUpperCase(java.util.Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}
}
