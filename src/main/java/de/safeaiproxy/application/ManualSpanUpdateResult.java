package de.safeaiproxy.application;

import java.util.Objects;

/**
 * Result of adding manual spans to an existing session.
 *
 * @param session updated (or unchanged) session
 * @param addedCount number of newly matched occurrences added
 */
public record ManualSpanUpdateResult(
		ProxySession session,
		int addedCount
) {
	public ManualSpanUpdateResult {
		Objects.requireNonNull(session, "session must not be null");
		if (addedCount < 0) {
			throw new IllegalArgumentException("addedCount must not be negative");
		}
	}
}
