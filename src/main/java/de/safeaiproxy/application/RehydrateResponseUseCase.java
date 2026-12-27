package de.safeaiproxy.application;

import de.safeaiproxy.domain.engine.RehydrationResult;
import de.safeaiproxy.domain.engine.Rehydrator;

import java.util.Objects;
import java.util.UUID;

/**
 * Use case resolving placeholders inside a cloud AI response using the session's RAM mapping.
 */
public final class RehydrateResponseUseCase {

	private final SessionStore sessionStore;
	private final Rehydrator rehydrator;

	public RehydrateResponseUseCase(SessionStore sessionStore, Rehydrator rehydrator) {
		this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore must not be null");
		this.rehydrator = Objects.requireNonNull(rehydrator, "rehydrator must not be null");
	}

	/**
	 * Re-hydrates {@code aiResponse} with a single linear pass using the session mapping.
	 * Unknown or hallucinated placeholders remain untouched and are listed in the result.
	 *
	 * @param sessionId active session ID
	 * @param aiResponse cloud AI response text
	 * @return re-hydration result including replacement count and unknown placeholders
	 * @throws SessionNotFoundException if the session does not exist or has expired
	 */
	public RehydrationResult rehydrate(UUID sessionId, String aiResponse) {
		Objects.requireNonNull(aiResponse, "aiResponse must not be null");
		ProxySession session = sessionId == null
				? null
				: sessionStore.findById(sessionId).orElse(null);
		if (session == null) {
			throw new SessionNotFoundException();
		}
		return rehydrator.rehydrate(aiResponse, session.placeholderToOriginal());
	}
}
