package de.safeaiproxy.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Objects;

/**
 * Configuration properties governing the volatile RAM-only session store.
 *
 * @param ttl sliding time-to-live for inactive sessions (default: 30 minutes)
 * @param maxSessions maximum number of concurrent sessions retained in RAM (default: 500)
 */
@ConfigurationProperties(prefix = "safeaiproxy.session")
public record SessionProperties(
		Duration ttl,
		int maxSessions
) {
	public SessionProperties {
		ttl = ttl == null ? Duration.ofMinutes(30) : ttl;
		if (ttl.isZero() || ttl.isNegative()) {
			throw new IllegalArgumentException("safeaiproxy.session.ttl must be positive");
		}
		if (maxSessions <= 0) {
			throw new IllegalArgumentException("safeaiproxy.session.max-sessions must be >= 1");
		}
		Objects.requireNonNull(ttl, "ttl must not be null");
	}

	/**
	 * Returns default session properties (30 min sliding TTL, max 500 concurrent sessions).
	 *
	 * @return default properties
	 */
	public static SessionProperties defaults() {
		return new SessionProperties(Duration.ofMinutes(30), 500);
	}
}
