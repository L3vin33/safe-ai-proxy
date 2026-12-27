package de.safeaiproxy.application;

import java.util.Objects;

/**
 * Metadata-only exception raised when in-memory PDF extraction fails or violates limits.
 * Never carries filenames, extracted text, or underlying parser exception messages.
 */
public final class PdfExtractionException extends RuntimeException {

	public enum Reason {
		EMPTY_FILE,
		FILE_TOO_LARGE,
		INVALID_OR_CORRUPT,
		ENCRYPTED,
		TOO_MANY_PAGES,
		NO_EXTRACTABLE_TEXT
	}

	private final Reason reason;

	public PdfExtractionException(Reason reason) {
		super("PDF extraction failed: " + Objects.requireNonNull(reason, "reason must not be null").name());
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}
}
