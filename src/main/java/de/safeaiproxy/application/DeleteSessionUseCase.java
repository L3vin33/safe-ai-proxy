package de.safeaiproxy.application;

import java.util.Objects;
import java.util.UUID;

/**
 * Use case immediately removing a session and all pseudonym mappings from RAM.
 */
public final class DeleteSessionUseCase {

	private final SessionStore sessionStore;

	public DeleteSessionUseCase(SessionStore sessionStore) {
		this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore must not be null");
	}

	/**
	 * Deletes the specified session immediately if {@code sessionId} is non-null.
	 *
	 * @param sessionId opaque session identifier (nullable)
	 */
	public void delete(UUID sessionId) {
		if (sessionId != null) {
			sessionStore.deleteById(sessionId);
		}
	}
}
