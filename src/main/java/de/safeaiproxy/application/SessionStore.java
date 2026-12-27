package de.safeaiproxy.application;

import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port for the volatile, RAM-only session store holding plaintext and pseudonym mappings.
 */
public interface SessionStore {

	/**
	 * Looks up a non-expired session by its opaque identifier and refreshes its sliding TTL.
	 *
	 * @param id session identifier (nullable)
	 * @return active session if present and not expired
	 */
	Optional<ProxySession> findById(UUID id);

	/**
	 * Inserts or replaces a session in RAM, enforcing expiration and capacity limits.
	 *
	 * @param session session to store
	 */
	void save(ProxySession session);

	/**
	 * Immediately deletes a session and its mappings from RAM if present.
	 *
	 * @param id session identifier (nullable)
	 */
	void deleteById(UUID id);

	/**
	 * Returns the current number of active (non-expired) sessions in RAM.
	 *
	 * @return active session count
	 */
	int size();
}
