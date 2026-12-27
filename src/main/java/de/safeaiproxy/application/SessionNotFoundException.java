package de.safeaiproxy.application;

/**
 * Thrown when an operation references a RAM session that does not exist or has expired.
 * Never includes plaintext or sensitive session identifiers in its message.
 */
public final class SessionNotFoundException extends RuntimeException {

	public SessionNotFoundException() {
		super("Session not found or expired");
	}
}
