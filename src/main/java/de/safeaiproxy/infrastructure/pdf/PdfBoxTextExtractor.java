package de.safeaiproxy.infrastructure.pdf;

import de.safeaiproxy.application.AnalyzePdfUseCase;
import de.safeaiproxy.application.PdfExtractionException;
import de.safeaiproxy.application.PdfTextExtractor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Apache PDFBox 3.x adapter performing strictly in-memory PDF parsing and text extraction
 * without writing files, filenames, or parser exception messages to disk or logs.
 */
@Component
public final class PdfBoxTextExtractor implements PdfTextExtractor {

	private static final Logger log = LoggerFactory.getLogger(PdfBoxTextExtractor.class);

	@Override
	public String extractText(byte[] pdfBytes) {
		if (pdfBytes == null || pdfBytes.length == 0) {
			throw new PdfExtractionException(PdfExtractionException.Reason.EMPTY_FILE);
		}
		if (pdfBytes.length > AnalyzePdfUseCase.MAX_FILE_SIZE_BYTES) {
			throw new PdfExtractionException(PdfExtractionException.Reason.FILE_TOO_LARGE);
		}

		try (PDDocument document = Loader.loadPDF(pdfBytes)) {
			if (document.isEncrypted()) {
				throw new PdfExtractionException(PdfExtractionException.Reason.ENCRYPTED);
			}
			if (document.getNumberOfPages() > MAX_PAGES) {
				throw new PdfExtractionException(PdfExtractionException.Reason.TOO_MANY_PAGES);
			}
			PDFTextStripper stripper = new PDFTextStripper();
			String text = stripper.getText(document);
			if (text == null || text.isBlank()) {
				throw new PdfExtractionException(PdfExtractionException.Reason.NO_EXTRACTABLE_TEXT);
			}
			return text;
		} catch (PdfExtractionException ex) {
			throw ex;
		} catch (InvalidPasswordException ex) {
			log.warn("Rejected encrypted PDF upload");
			throw new PdfExtractionException(PdfExtractionException.Reason.ENCRYPTED);
		} catch (IOException | RuntimeException ex) {
			log.warn("Rejected invalid or unreadable PDF ({})", ex.getClass().getSimpleName());
			throw new PdfExtractionException(PdfExtractionException.Reason.INVALID_OR_CORRUPT);
		}
	}
}
