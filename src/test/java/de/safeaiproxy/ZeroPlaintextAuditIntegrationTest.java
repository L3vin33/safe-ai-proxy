package de.safeaiproxy;

import de.safeaiproxy.application.ProxySession;
import de.safeaiproxy.application.SessionStore;
import de.safeaiproxy.web.WorkbenchController;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class ZeroPlaintextAuditIntegrationTest {

	private static final List<String> FORBIDDEN_MARKERS = List.of(
			"sonderfall",
			"clara",
			"example.org",
			"de893704",
			"a123456789",
			"geheim-projekt",
			"alpha-99",
			"patient_clara",
			"befund.pdf",
			"max-mustermann",
			"mustermann",
			"gehaltsabrechnung",
			"2026.pdf",
			".pdf",
			"[person_",
			"[email_",
			"[iban_",
			"[secret_",
			"[insurance_id_"
	);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private SessionStore sessionStore;

	@BeforeEach
	void cleanAuditLog() {
		jdbcTemplate.update("DELETE FROM audit_log");
	}

	@Test
	void persistsStrictlyZeroPlaintextMetadataAcrossAllColumnsAndTables() throws Exception {
		MockHttpSession httpSession = new MockHttpSession();
		String input = "Dr. Clara Sonderfall (clara.sonderfall@example.org), IBAN DE89370400440532013000, "
				+ "KVNR A123456789, Akte patient_clara_sonderfall_befund.pdf, Code GEHEIM-PROJEKT-ALPHA-99.";

		mockMvc.perform(post("/analyze")
						.session(httpSession)
						.param("policyProfile", "HEALTHCARE_CUSTOMER_SERVICE")
						.param("text", input))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		mockMvc.perform(post("/spans/manual")
						.session(httpSession)
						.param("term", "GEHEIM-PROJEKT-ALPHA-99")
						.param("entityType", "SECRET")
						.param("matchAllOccurrences", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		UUID sessionId = UUID.fromString((String) httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID));
		int detectedCount = sessionStore.findById(sessionId).orElseThrow().detectedSpans().size();
		assertThat(detectedCount).isGreaterThanOrEqualTo(3);

		// Intentionally deselect the last span so manual_edits_count covers both manual add + deselection
		String[] selected = new String[detectedCount - 1];
		for (int i = 0; i < selected.length; i++) {
			selected[i] = String.valueOf(i);
		}
		mockMvc.perform(post("/pseudonymize")
						.session(httpSession)
						.param("selectedSpanIndices", selected))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		mockMvc.perform(post("/rehydrate")
						.session(httpSession)
						.param("aiResponse", "Antwort zu [PERSON_1] und [SECRET_1]"))
				.andExpect(status().isOk());

		List<Map<String, Object>> auditRows = jdbcTemplate.queryForList("SELECT * FROM audit_log");
		List<Map<String, Object>> countRows = jdbcTemplate.queryForList("SELECT * FROM audit_log_entity_counts");

		assertThat(auditRows).hasSize(1);
		assertThat(countRows).isNotEmpty();

		Map<String, Object> auditRow = auditRows.get(0);
		int dbDetectedCount = ((Number) auditRow.get("DETECTED_ENTITY_COUNT")).intValue();
		int dbManualEdits = ((Number) auditRow.get("MANUAL_EDITS_COUNT")).intValue();
		int dbCountSum = countRows.stream()
				.mapToInt(row -> ((Number) row.get("ENTITY_COUNT")).intValue())
				.sum();

		assertThat(dbDetectedCount).isEqualTo(dbCountSum);
		assertThat(dbManualEdits).isGreaterThanOrEqualTo(2);
		assertThat(auditRow.get("POLICY_PROFILE")).isEqualTo("HEALTHCARE_CUSTOMER_SERVICE");
		assertThat(auditRow.get("SOURCE_TYPE")).isEqualTo("TEXT");

		assertTableContainsNoForbiddenSubstrings("audit_log", auditRows);
		assertTableContainsNoForbiddenSubstrings("audit_log_entity_counts", countRows);
	}

	@Test
	void persistsZeroPlaintextAndZeroFilenameOnSyntheticPdfUpload() throws Exception {
		byte[] pdfBytes = createSyntheticPdf(
				"Herr Max Mustermann, IBAN DE89370400440532013000, Mail max.mustermann@example.org"
		);
		MockMultipartFile upload = new MockMultipartFile(
				"file",
				"max-mustermann-gehaltsabrechnung-2026.pdf",
				"application/pdf",
				pdfBytes
		);
		MockHttpSession httpSession = new MockHttpSession();

		mockMvc.perform(multipart("/analyze/pdf")
						.file(upload)
						.session(httpSession)
						.param("policyProfile", "GDPR_STANDARD"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		List<String> sessionAttrNames = java.util.Collections.list(httpSession.getAttributeNames());
		assertThat(sessionAttrNames)
				.contains(WorkbenchController.SESSION_ATTR_PROXY_ID)
				.allMatch(name -> name.equals(WorkbenchController.SESSION_ATTR_PROXY_ID)
						|| name.equals("org.springframework.web.servlet.support.SessionFlashMapManager.FLASH_MAPS"));
		for (String name : sessionAttrNames) {
			String val = String.valueOf(httpSession.getAttribute(name)).toLowerCase(Locale.ROOT);
			assertThat(val)
					.doesNotContain("mustermann")
					.doesNotContain("gehaltsabrechnung")
					.doesNotContain("de893704")
					.doesNotContain("example.org")
					.doesNotContain(".pdf");
		}

		UUID sessionId = UUID.fromString((String) httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID));
		ProxySession session = sessionStore.findById(sessionId).orElseThrow();
		assertThat(session.toString().toLowerCase(Locale.ROOT))
				.doesNotContain("mustermann")
				.doesNotContain("gehaltsabrechnung")
				.doesNotContain("de893704")
				.doesNotContain("example.org");

		int detectedCount = session.detectedSpans().size();
		assertThat(detectedCount).isGreaterThanOrEqualTo(3);

		String[] selected = new String[detectedCount];
		for (int i = 0; i < detectedCount; i++) {
			selected[i] = String.valueOf(i);
		}
		mockMvc.perform(post("/pseudonymize")
						.session(httpSession)
						.param("selectedSpanIndices", selected))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		mockMvc.perform(post("/rehydrate")
						.session(httpSession)
						.param("aiResponse", "Hallo [PERSON_1], Konto [IBAN_1]"))
				.andExpect(status().isOk());

		List<Map<String, Object>> auditRows = jdbcTemplate.queryForList("SELECT * FROM audit_log");
		List<Map<String, Object>> countRows = jdbcTemplate.queryForList("SELECT * FROM audit_log_entity_counts");

		assertThat(auditRows).hasSize(1);
		assertThat(countRows).isNotEmpty();

		Map<String, Object> auditRow = auditRows.get(0);
		assertThat(auditRow.get("SOURCE_TYPE")).isEqualTo("PDF");
		assertThat(auditRow.get("POLICY_PROFILE")).isEqualTo("GDPR_STANDARD");
		int dbDetectedCount = ((Number) auditRow.get("DETECTED_ENTITY_COUNT")).intValue();
		int dbCountSum = countRows.stream()
				.mapToInt(row -> ((Number) row.get("ENTITY_COUNT")).intValue())
				.sum();
		assertThat(dbDetectedCount).isEqualTo(dbCountSum);

		assertTableContainsNoForbiddenSubstrings("audit_log", auditRows);
		assertTableContainsNoForbiddenSubstrings("audit_log_entity_counts", countRows);
	}

	private static byte[] createSyntheticPdf(String text) throws IOException {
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
			doc.save(out);
			return out.toByteArray();
		}
	}

	private static void assertTableContainsNoForbiddenSubstrings(String tableName, List<Map<String, Object>> rows) {
		for (Map<String, Object> row : rows) {
			for (Map.Entry<String, Object> entry : row.entrySet()) {
				String value = entry.getValue() == null ? "" : entry.getValue().toString().toLowerCase(Locale.ROOT);
				for (String forbidden : FORBIDDEN_MARKERS) {
					assertThat(value)
							.as("Table %s column %s must not contain forbidden marker '%s'", tableName, entry.getKey(), forbidden)
							.doesNotContain(forbidden);
				}
			}
		}
	}
}
