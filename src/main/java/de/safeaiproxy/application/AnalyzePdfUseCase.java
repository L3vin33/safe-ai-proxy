package de.safeaiproxy.application;

import de.safeaiproxy.domain.PolicyProfile;

import java.util.Objects;
import java.util.UUID;

/**
 * Use case extracting text from an in-memory PDF payload, enforcing size and text-length bounds,
 * and delegating to {@link AnalyzeTextUseCase} with {@link AuditSourceType#PDF}.
 */
public final class AnalyzePdfUseCase {

	public static final int MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024;
	public static final int MAX_TEXT_LENGTH = 50_000;

	private final PdfTextExtractor pdfTextExtractor;
	private final AnalyzeTextUseCase analyzeTextUseCase;

	public AnalyzePdfUseCase(PdfTextExtractor pdfTextExtractor, AnalyzeTextUseCase analyzeTextUseCase) {
		this.pdfTextExtractor = Objects.requireNonNull(pdfTextExtractor, "pdfTextExtractor must not be null");
		this.analyzeTextUseCase = Objects.requireNonNull(analyzeTextUseCase, "analyzeTextUseCase must not be null");
	}

	/**
	 * Extracts text from {@code pdfBytes} strictly in memory, truncating safely at
	 * {@link #MAX_TEXT_LENGTH} UTF-16 code units if needed, and starts the detection workflow.
	 *
	 * @param existingSessionId optional existing session ID (nullable)
	 * @param pdfBytes raw PDF bytes
	 * @param policyProfile active policy profile
	 * @return {@link AnalyzePdfResult} containing the stored session and truncation flag
	 * @throws PdfExtractionException if the payload violates PDF limits or yields no usable text
	 */
	public AnalyzePdfResult analyzePdf(UUID existingSessionId, byte[] pdfBytes, PolicyProfile policyProfile) {
		Objects.requireNonNull(policyProfile, "policyProfile must not be null");
		if (pdfBytes == null || pdfBytes.length == 0) {
			throw new PdfExtractionException(PdfExtractionException.Reason.EMPTY_FILE);
		}
		if (pdfBytes.length > MAX_FILE_SIZE_BYTES) {
			throw new PdfExtractionException(PdfExtractionException.Reason.FILE_TOO_LARGE);
		}

		String extracted = pdfTextExtractor.extractText(pdfBytes);
		if (extracted == null || extracted.isBlank()) {
			throw new PdfExtractionException(PdfExtractionException.Reason.NO_EXTRACTABLE_TEXT);
		}

		boolean truncated = false;
		String effectiveText = extracted;
		if (extracted.length() > MAX_TEXT_LENGTH) {
			int cut = MAX_TEXT_LENGTH;
			if (Character.isHighSurrogate(extracted.charAt(cut - 1))) {
				cut--;
			}
			effectiveText = extracted.substring(0, cut);
			truncated = true;
			if (effectiveText.isBlank()) {
				throw new PdfExtractionException(PdfExtractionException.Reason.NO_EXTRACTABLE_TEXT);
			}
		}

		ProxySession session = analyzeTextUseCase.analyze(
				existingSessionId,
				effectiveText,
				policyProfile,
				AuditSourceType.PDF
		);
		return new AnalyzePdfResult(session, truncated);
	}
}
