package de.safeaiproxy.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration properties for the local Ollama REST adapter.
 *
 * @param baseUrl base URL of the local Ollama server
 * @param model configured Ollama model tag
 * @param connectTimeout HTTP connect timeout
 * @param readTimeout HTTP read timeout
 * @param enabled whether LLM-based detection is enabled
 */
@ConfigurationProperties(prefix = "safeaiproxy.ollama")
public record OllamaProperties(
		String baseUrl,
		String model,
		Duration connectTimeout,
		Duration readTimeout,
		boolean enabled
) {
	public OllamaProperties {
		baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "http://localhost:11434" : baseUrl.trim();
		model = (model == null || model.isBlank()) ? "qwen2.5:7b" : model.trim();
		connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
		readTimeout = readTimeout == null ? Duration.ofSeconds(30) : readTimeout;
		if (connectTimeout.isZero() || connectTimeout.isNegative()) {
			throw new IllegalArgumentException("safeaiproxy.ollama.connect-timeout must be positive");
		}
		if (readTimeout.isZero() || readTimeout.isNegative()) {
			throw new IllegalArgumentException("safeaiproxy.ollama.read-timeout must be positive");
		}
	}
}
