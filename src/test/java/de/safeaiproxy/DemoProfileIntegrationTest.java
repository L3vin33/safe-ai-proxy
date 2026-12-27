package de.safeaiproxy;

import de.safeaiproxy.application.ProxySession;
import de.safeaiproxy.application.SessionStore;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DemoProfileIntegrationTest {

	private static final List<String> PDF_FORBIDDEN_DB_MARKERS = List.of(
			"clara",
			"sonderfall",
			"arztbrief",
			"2026.pdf",
			".pdf",
			"a123456780",
			"example.org",
			"[person_",
			"[insurance_id_",
			"[email_"
	);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SessionStore sessionStore;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void cleanAuditLog() {
		jdbcTemplate.update("DELETE FROM audit_log");
	}

	@Test
	void executesFullDemoWorkflowWithCollisionProtectionReviewEditsMultiTurnSinglePassAndImmediateDelete() throws Exception {
		// 1. Landing page & local Bootstrap WebJars
		mockMvc.perform(get("/"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/webjars/bootstrap/css/bootstrap.min.css"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/webjars/bootstrap/js/bootstrap.bundle.min.js"))
				.andExpect(status().isOk());

		MockHttpSession httpSession = new MockHttpSession();

		// 2. First analysis with explicit policy + literal [PERSON_1] in source text (collision protection)
		String firstInput = "Bezug zu [PERSON_1]: Herr Max Mustermann von der Musterwerk GmbH aus Berlin, "
				+ "max@example.org, Projektcode PROJEKT-NORDSTERN-77.";
		mockMvc.perform(post("/analyze")
						.session(httpSession)
						.param("policyProfile", "HEALTHCARE_CUSTOMER_SERVICE")
						.param("text", firstInput))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		String rawId = (String) httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID);
		assertThat(rawId).isNotBlank();
		UUID sessionId = UUID.fromString(rawId);

		// 3. Human-in-the-Loop review: add a manual SECRET span (+1 manual edit)
		mockMvc.perform(post("/spans/manual")
						.session(httpSession)
						.param("term", "PROJEKT-NORDSTERN-77")
						.param("entityType", "SECRET")
						.param("matchAllOccurrences", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		ProxySession afterManualSession = sessionStore.findById(sessionId).orElseThrow();
		List<TextSpan> firstSpans = afterManualSession.detectedSpans();
		List<String> selectedWithoutLocation = new ArrayList<>();
		int deselectedLocationCount = 0;
		for (int i = 0; i < firstSpans.size(); i++) {
			if (firstSpans.get(i).entityType() == EntityType.LOCATION) {
				deselectedLocationCount++;
			} else {
				selectedWithoutLocation.add(String.valueOf(i));
			}
		}
		assertThat(deselectedLocationCount).isEqualTo(1);

		// 4. Pseudonymize while intentionally deselecting LOCATION (+1 deselection -> manual_edits_count == 2)
		mockMvc.perform(post("/pseudonymize")
						.session(httpSession)
						.param("selectedSpanIndices", selectedWithoutLocation.toArray(String[]::new)))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		String firstPseudoHtml = mockMvc.perform(get("/").session(httpSession))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(firstPseudoHtml)
				.contains("Demo-Modus")
				.contains("Bezug zu [PERSON_1]:")
				.contains("[PERSON_2]")
				.contains("[ORGANIZATION_1]")
				.contains("aus Berlin,")
				.contains("[EMAIL_1]")
				.contains("[SECRET_1]")
				.doesNotContain("[LOCATION_1]");

		// Verify H2 audit metadata consistency after manual add + span deselection
		List<Map<String, Object>> firstTurnAuditRows = jdbcTemplate.queryForList("SELECT * FROM audit_log");
		assertThat(firstTurnAuditRows).hasSize(1);
		Map<String, Object> firstAudit = firstTurnAuditRows.get(0);
		int firstDetectedCount = ((Number) firstAudit.get("DETECTED_ENTITY_COUNT")).intValue();
		int firstManualEdits = ((Number) firstAudit.get("MANUAL_EDITS_COUNT")).intValue();
		Integer firstCountSum = jdbcTemplate.queryForObject(
				"SELECT COALESCE(SUM(entity_count), 0) FROM audit_log_entity_counts WHERE audit_log_id = ?",
				Integer.class,
				firstAudit.get("ID")
		);
		assertThat(firstManualEdits).isEqualTo(2);
		assertThat(firstDetectedCount).isEqualTo(selectedWithoutLocation.size()).isEqualTo(firstCountSum);

		// 5. Second analysis in same session: preserves [PERSON_2] for Max Mustermann + single-pass injection marker
		String secondInput = "Folge-Notiz zu [PERSON_1]: Frau Erika Beispiel, Herr Max Mustermann, "
				+ "Vermerk NOTIZ-[PERSON_2]-INTERN.";
		mockMvc.perform(post("/analyze").session(httpSession).param("text", secondInput))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));
		mockMvc.perform(post("/spans/manual")
						.session(httpSession)
						.param("term", "NOTIZ-[PERSON_2]-INTERN")
						.param("entityType", "SECRET")
						.param("matchAllOccurrences", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		int secondDetected = sessionStore.findById(sessionId).orElseThrow().detectedSpans().size();
		String[] selectAllSecond = new String[secondDetected];
		for (int i = 0; i < secondDetected; i++) {
			selectAllSecond[i] = String.valueOf(i);
		}
		mockMvc.perform(post("/pseudonymize")
						.session(httpSession)
						.param("selectedSpanIndices", selectAllSecond))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		String secondPseudoHtml = mockMvc.perform(get("/").session(httpSession))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(secondPseudoHtml)
				.contains("Folge-Notiz zu [PERSON_1]:")
				.contains("[PERSON_3]")
				.contains("[PERSON_2]")
				.contains("[SECRET_2]");

		// 6. Single-pass re-hydration: known placeholders + non-recursive expansion + hallucinated [PERSON_99] warning
		String rehydrateHtml = mockMvc.perform(post("/rehydrate")
						.session(httpSession)
						.param("aiResponse", "Hallo [PERSON_2] und [PERSON_3], Referenz [SECRET_2], bitte informiere [PERSON_99]."))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(rehydrateHtml)
				.contains("Hallo Max Mustermann und Erika Beispiel, Referenz NOTIZ-[PERSON_2]-INTERN, bitte informiere [PERSON_99].")
				.contains("Achtung — unbekannte oder halluzinierte Platzhalter erkannt:")
				.contains("[PERSON_99]");

		// 7. Immediate session delete wipes RAM store and clears HttpSession attribute
		mockMvc.perform(post("/session/delete").session(httpSession))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashInfo", "Sitzung und alle Zuordnungen wurden sofort aus dem RAM gelöscht."));
		assertThat(sessionStore.findById(sessionId)).isEmpty();
		assertThat(httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID)).isNull();

		// 8. Subsequent follow-up calls with a stale session ID are cleanly rejected with German warning banner
		for (String endpoint : List.of("/rehydrate", "/pseudonymize", "/spans/manual")) {
			httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, sessionId.toString());
			var request = post(endpoint).session(httpSession);
			if (endpoint.equals("/rehydrate")) {
				request = request.param("aiResponse", "Hallo [PERSON_2]");
			} else if (endpoint.equals("/spans/manual")) {
				request = request.param("term", "Mustermann").param("entityType", "PERSON");
			}
			mockMvc.perform(request)
					.andExpect(status().is3xxRedirection())
					.andExpect(redirectedUrl("/"))
					.andExpect(flash().attributeExists("flashWarning"));
		}

		// 9. Dashboard reflects recorded demo runs and supports valid + tolerant invalid filters
		String dashboardHtml = mockMvc.perform(get("/dashboard"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(dashboardHtml)
				.contains("Zero-Plaintext Metrik-Dashboard")
				.contains("Gesundheitsdaten / Kundenservice")
				.contains("DSGVO-Standard")
				.contains("Demo-Modus");

		String filteredHtml = mockMvc.perform(get("/dashboard")
						.param("policy", "HEALTHCARE_CUSTOMER_SERVICE")
						.param("mode", "DEMO"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(filteredHtml)
				.contains("Gesundheitsdaten / Kundenservice")
				.contains("Demo-Modus");

		mockMvc.perform(get("/dashboard")
						.param("policy", "UNKNOWN_POLICY")
						.param("mode", "INVALID_MODE"))
				.andExpect(status().isOk());
	}

	@Test
	void executesEndToEndPdfUploadWorkflowWithPiiFilenameAndGuaranteesZeroPlaintextInH2() throws Exception {
		byte[] pdfBytes = createSyntheticPdf(
				"Dr. Clara Sonderfall, KVNR A123456780, clara.sonderfall@example.org"
		);
		MockMultipartFile upload = new MockMultipartFile(
				"file",
				"clara-sonderfall-arztbrief-2026.pdf",
				"application/pdf",
				pdfBytes
		);
		MockHttpSession httpSession = new MockHttpSession();

		mockMvc.perform(multipart("/analyze/pdf")
						.file(upload)
						.session(httpSession)
						.param("policyProfile", "HEALTHCARE_CUSTOMER_SERVICE"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		UUID sessionId = UUID.fromString((String) httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID));
		int detected = sessionStore.findById(sessionId).orElseThrow().detectedSpans().size();
		assertThat(detected).isGreaterThanOrEqualTo(3);

		String[] selected = new String[detected];
		for (int i = 0; i < detected; i++) {
			selected[i] = String.valueOf(i);
		}
		mockMvc.perform(post("/pseudonymize")
						.session(httpSession)
						.param("selectedSpanIndices", selected))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		String rehydratedHtml = mockMvc.perform(post("/rehydrate")
						.session(httpSession)
						.param("aiResponse", "Antwort an [PERSON_1] ([INSURANCE_ID_1])"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(rehydratedHtml)
				.contains("Clara Sonderfall")
				.contains("A123456780");

		String dashboardHtml = mockMvc.perform(get("/dashboard"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(dashboardHtml)
				.contains(">PDF</td>")
				.contains("Gesundheitsdaten / Kundenservice")
				.doesNotContain("clara")
				.doesNotContain("sonderfall")
				.doesNotContain("arztbrief");

		// Verify Zero-Plaintext and Zero-Filename guarantee directly across H2 tables
		List<Map<String, Object>> auditRows = jdbcTemplate.queryForList("SELECT * FROM audit_log");
		List<Map<String, Object>> countRows = jdbcTemplate.queryForList("SELECT * FROM audit_log_entity_counts");
		assertThat(auditRows).hasSize(1);
		assertThat(countRows).isNotEmpty();

		Map<String, Object> auditRow = auditRows.get(0);
		assertThat(auditRow.get("SOURCE_TYPE")).isEqualTo("PDF");
		assertThat(auditRow.get("POLICY_PROFILE")).isEqualTo("HEALTHCARE_CUSTOMER_SERVICE");
		int dbDetectedCount = ((Number) auditRow.get("DETECTED_ENTITY_COUNT")).intValue();
		int dbCountSum = countRows.stream()
				.mapToInt(row -> ((Number) row.get("ENTITY_COUNT")).intValue())
				.sum();
		assertThat(dbDetectedCount).isEqualTo(dbCountSum);

		assertRowsContainNoForbiddenSubstrings("audit_log", auditRows);
		assertRowsContainNoForbiddenSubstrings("audit_log_entity_counts", countRows);

		mockMvc.perform(post("/session/delete").session(httpSession))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));
		assertThat(sessionStore.findById(sessionId)).isEmpty();
	}

	@Test
	void runsEvaluationSuiteInDemoProfileWithPositiveDeltaAndZeroAuditEntries() throws Exception {
		String overviewHtml = mockMvc.perform(get("/eval"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(overviewHtml).contains("Evaluation starten");

		for (String policy : List.of("HEALTHCARE_CUSTOMER_SERVICE", "GDPR_STANDARD")) {
			String resultHtml = mockMvc.perform(post("/eval/run").param("policyProfile", policy))
					.andExpect(status().isOk())
					.andReturn()
					.getResponse()
					.getContentAsString(StandardCharsets.UTF_8);
			assertThat(resultHtml)
					.contains("Strict Exact Match")
					.contains("1:1 Overlap-Match")
					.contains("Demo-Modus")
					.contains("text-bg-success")
					.containsPattern("\\+[1-9]\\d*,\\d Pp");
		}

		Long auditCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_log", Long.class);
		assertThat(auditCount).isZero();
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

	private static void assertRowsContainNoForbiddenSubstrings(String tableName, List<Map<String, Object>> rows) {
		for (Map<String, Object> row : rows) {
			for (Map.Entry<String, Object> entry : row.entrySet()) {
				String value = entry.getValue() == null ? "" : entry.getValue().toString().toLowerCase(Locale.ROOT);
				for (String forbidden : PDF_FORBIDDEN_DB_MARKERS) {
					assertThat(value)
							.as("Table %s column %s must not contain forbidden marker '%s'", tableName, entry.getKey(), forbidden)
							.doesNotContain(forbidden);
				}
			}
		}
	}
}
