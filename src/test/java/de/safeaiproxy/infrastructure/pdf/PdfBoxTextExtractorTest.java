package de.safeaiproxy.infrastructure.pdf;

import de.safeaiproxy.application.AnalyzePdfUseCase;
import de.safeaiproxy.application.PdfExtractionException;
import de.safeaiproxy.application.PdfExtractionException.Reason;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfBoxTextExtractorTest {

	private final PdfBoxTextExtractor extractor = new PdfBoxTextExtractor();

	@Test
	void extractsTextFromValidSinglePagePdf() throws IOException {
		byte[] pdf = createPdfWithText(1, "Herr Max Mustermann, mail@example.org");

		String extracted = extractor.extractText(pdf);

		assertThat(extracted).contains("Max Mustermann").contains("mail@example.org");
	}

	@Test
	void allowsPdfWithExactlyFiftyPages() throws IOException {
		byte[] pdf = createPdfWithText(50, "Synthetischer Inhalt Seite 1");

		String extracted = extractor.extractText(pdf);

		assertThat(extracted).contains("Synthetischer Inhalt Seite 1");
	}

	@Test
	void rejectsPdfWithMoreThanFiftyPages() throws IOException {
		byte[] pdf = createPdfWithText(51, "Zu viele Seiten");

		assertThatThrownBy(() -> extractor.extractText(pdf))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(Reason.TOO_MANY_PAGES);
	}

	@Test
	void rejectsPdfWithoutExtractableText() throws IOException {
		byte[] pdf = createPdfWithText(1, null);

		assertThatThrownBy(() -> extractor.extractText(pdf))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(Reason.NO_EXTRACTABLE_TEXT);
	}

	@Test
	void rejectsEncryptedPdf() throws IOException {
		byte[] pdf = createEncryptedPdf("Vertraulich");

		assertThatThrownBy(() -> extractor.extractText(pdf))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(Reason.ENCRYPTED);
	}

	@Test
	void rejectsCorruptEmptyNullAndOversizedPayloads() {
		assertThatThrownBy(() -> extractor.extractText("not-a-pdf".getBytes(StandardCharsets.UTF_8)))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(Reason.INVALID_OR_CORRUPT);

		assertThatThrownBy(() -> extractor.extractText(new byte[0]))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(Reason.EMPTY_FILE);

		assertThatThrownBy(() -> extractor.extractText(null))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(Reason.EMPTY_FILE);

		byte[] oversized = new byte[AnalyzePdfUseCase.MAX_FILE_SIZE_BYTES + 1];
		assertThatThrownBy(() -> extractor.extractText(oversized))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(Reason.FILE_TOO_LARGE);
	}

	private static byte[] createPdfWithText(int pages, String firstPageText) throws IOException {
		try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
			for (int i = 0; i < pages; i++) {
				PDPage page = new PDPage();
				doc.addPage(page);
				if (i == 0 && firstPageText != null) {
					try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
						stream.beginText();
						stream.setFont(font, 12);
						stream.newLineAtOffset(72, 720);
						stream.showText(firstPageText);
						stream.endText();
					}
				}
			}
			doc.save(out);
			return out.toByteArray();
		}
	}

	private static byte[] createEncryptedPdf(String text) throws IOException {
		try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			PDPage page = new PDPage();
			doc.addPage(page);
			try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
				stream.beginText();
				stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
				stream.newLineAtOffset(72, 720);
				stream.showText(text);
				stream.endText();
			}
			StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-pw", "user-pw", new AccessPermission());
			policy.setEncryptionKeyLength(128);
			doc.protect(policy);
			doc.save(out);
			return out.toByteArray();
		}
	}
}
