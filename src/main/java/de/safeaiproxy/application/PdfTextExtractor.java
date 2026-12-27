package de.safeaiproxy.application;

/**
 * Port for strictly in-memory PDF text extraction enforcing page limits without touching disk.
 */
public interface PdfTextExtractor {

	int MAX_PAGES = 50;

	/**
	 * Extracts plain text from an in-memory PDF payload.
	 *
	 * @param pdfBytes raw PDF bytes
	 * @return non-blank extracted text
	 * @throws PdfExtractionException if the payload is empty, invalid, encrypted, exceeds limits, or has no text
	 */
	String extractText(byte[] pdfBytes);
}
