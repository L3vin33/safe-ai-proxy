package de.safeaiproxy.web;

import de.safeaiproxy.application.AnalyzePdfResult;
import de.safeaiproxy.application.AnalyzePdfUseCase;
import de.safeaiproxy.application.AnalyzeTextUseCase;
import de.safeaiproxy.application.DeleteSessionUseCase;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.application.ManualSpanUpdateResult;
import de.safeaiproxy.application.PdfExtractionException;
import de.safeaiproxy.application.ProxySession;
import de.safeaiproxy.application.RehydrateResponseUseCase;
import de.safeaiproxy.application.ReviewAndPseudonymizeUseCase;
import de.safeaiproxy.application.SessionNotFoundException;
import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.domain.engine.RehydrationResult;
import de.safeaiproxy.web.dto.AnalyzeTextForm;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(WorkbenchController.class)
class WorkbenchControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AnalyzeTextUseCase analyzeTextUseCase;

	@MockitoBean
	private AnalyzePdfUseCase analyzePdfUseCase;

	@MockitoBean
	private ReviewAndPseudonymizeUseCase reviewAndPseudonymizeUseCase;

	@MockitoBean
	private RehydrateResponseUseCase rehydrateResponseUseCase;

	@MockitoBean
	private DeleteSessionUseCase deleteSessionUseCase;

	@Test
	void rendersEmptyWorkbenchWithDynamicDefaultPolicyLabel() throws Exception {
		mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(view().name("index"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString(PolicyProfile.GDPR_STANDARD.displayNameDe())));
	}

	@Test
	void validatesAnalyzeInputForBlankAndOversizedText() throws Exception {
		mockMvc.perform(post("/analyze").param("text", "   "))
				.andExpect(status().isOk())
				.andExpect(view().name("index"))
				.andExpect(model().attributeHasFieldErrors("analyzeForm", "text"));

		String tooLong = "x".repeat(AnalyzeTextForm.MAX_TEXT_LENGTH + 1);
		mockMvc.perform(post("/analyze").param("text", tooLong))
				.andExpect(status().isOk())
				.andExpect(view().name("index"))
				.andExpect(model().attributeHasFieldErrors("analyzeForm", "text"));
	}

	@Test
	void storesOnlyOpaqueUuidInHttpSessionOnAnalyze() throws Exception {
		UUID sessionId = UUID.randomUUID();
		String plaintext = "SYNTHETIC_SECRET_INPUT_123";
		ProxySession created = new ProxySession(
				sessionId,
				plaintext,
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DETERMINISTIC,
				true,
				List.of(new TextSpan(0, 9, EntityType.PERSON, DetectionSource.DETERMINISTIC)),
				List.of(new TextSpan(0, 9, EntityType.PERSON, DetectionSource.DETERMINISTIC)),
				null,
				Map.of(),
				Map.of(),
				Instant.EPOCH,
				1L,
				0
		);
		when(analyzeTextUseCase.analyze(null, plaintext, PolicyProfile.GDPR_STANDARD)).thenReturn(created);

		MockHttpSession httpSession = new MockHttpSession();
		mockMvc.perform(post("/analyze").session(httpSession).param("text", plaintext))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		assertThat(httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID))
				.isEqualTo(sessionId.toString());
		assertThat(httpSession.getAttributeNames().asIterator())
				.toIterable()
				.containsExactly(WorkbenchController.SESSION_ATTR_PROXY_ID);
	}

	@Test
	void showsOllamaFallbackBannerWhenSessionIsDegraded() throws Exception {
		UUID sessionId = UUID.randomUUID();
		ProxySession degraded = new ProxySession(
				sessionId,
				"Max Mustermann",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DETERMINISTIC,
				true,
				List.of(),
				List.of(),
				null,
				Map.of(),
				Map.of(),
				Instant.EPOCH,
				2L,
				0
		);
		when(reviewAndPseudonymizeUseCase.findSession(sessionId)).thenReturn(Optional.of(degraded));

		MockHttpSession httpSession = new MockHttpSession();
		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, sessionId.toString());

		mockMvc.perform(get("/").session(httpSession))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString(
						"Ollama nicht erreichbar – nur deterministische Erkennung aktiv"
				)));
	}

	@Test
	void handlesExpiredOrMissingSessionWithFriendlyGermanRedirectInsteadOfHttp500() throws Exception {
		UUID expiredId = UUID.randomUUID();
		MockHttpSession httpSession = new MockHttpSession();
		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, expiredId.toString());

		when(reviewAndPseudonymizeUseCase.addManualSpans(eq(expiredId), any(), any(), eq(true)))
				.thenThrow(new SessionNotFoundException());
		when(reviewAndPseudonymizeUseCase.pseudonymize(eq(expiredId), any()))
				.thenThrow(new SessionNotFoundException());
		when(rehydrateResponseUseCase.rehydrate(eq(expiredId), any()))
				.thenThrow(new SessionNotFoundException());

		mockMvc.perform(post("/spans/manual")
						.session(httpSession)
						.param("term", "Orion")
						.param("entityType", "ORGANIZATION")
						.param("matchAllOccurrences", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashWarning", WorkbenchController.EXPIRED_SESSION_MESSAGE_DE));

		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, expiredId.toString());
		mockMvc.perform(post("/pseudonymize").session(httpSession))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashWarning", WorkbenchController.EXPIRED_SESSION_MESSAGE_DE));

		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, expiredId.toString());
		mockMvc.perform(post("/rehydrate").session(httpSession).param("aiResponse", "Hallo [PERSON_1]"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashWarning", WorkbenchController.EXPIRED_SESSION_MESSAGE_DE));
	}

	@Test
	void handlesManualSpanTermNotFoundAndRehydrateOversizedValidation() throws Exception {
		UUID sessionId = UUID.randomUUID();
		ProxySession session = new ProxySession(
				sessionId,
				"Test",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DEMO,
				false,
				List.of(),
				List.of(),
				"[PERSON_1]",
				Map.of("[PERSON_1]", "Test"),
				Map.of(EntityType.PERSON, 1),
				Instant.EPOCH,
				3L,
				0
		);
		when(reviewAndPseudonymizeUseCase.addManualSpans(sessionId, "Missing", EntityType.PERSON, true))
				.thenReturn(new ManualSpanUpdateResult(session, 0));

		MockHttpSession httpSession = new MockHttpSession();
		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, sessionId.toString());

		mockMvc.perform(post("/spans/manual")
						.session(httpSession)
						.param("term", "Missing")
						.param("entityType", "PERSON")
						.param("matchAllOccurrences", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashInfo", WorkbenchController.MANUAL_TERM_NOT_FOUND_MESSAGE_DE));

		String tooLong = "y".repeat(50_001);
		when(reviewAndPseudonymizeUseCase.findSession(sessionId)).thenReturn(Optional.of(session));
		mockMvc.perform(post("/rehydrate").session(httpSession).param("aiResponse", tooLong))
				.andExpect(status().isOk())
				.andExpect(view().name("index"))
				.andExpect(model().attributeHasFieldErrors("rehydrateForm", "aiResponse"));
	}

	@Test
	void rehydratesDirectlyWithoutRedirectAndDeletesSessionImmediately() throws Exception {
		UUID sessionId = UUID.randomUUID();
		ProxySession session = new ProxySession(
				sessionId,
				"Erika Beispiel",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DEMO,
				false,
				List.of(),
				List.of(),
				"[PERSON_1]",
				Map.of("[PERSON_1]", "Erika Beispiel"),
				Map.of(EntityType.PERSON, 1),
				Instant.EPOCH,
				4L,
				0
		);
		RehydrationResult rehydrationResult = new RehydrationResult(
				"Hallo Erika Beispiel und [PERSON_99]",
				1,
				List.of("[PERSON_99]")
		);
		when(reviewAndPseudonymizeUseCase.findSession(sessionId)).thenReturn(Optional.of(session));
		when(rehydrateResponseUseCase.rehydrate(sessionId, "Hallo [PERSON_1] und [PERSON_99]"))
				.thenReturn(rehydrationResult);

		MockHttpSession httpSession = new MockHttpSession();
		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, sessionId.toString());

		mockMvc.perform(post("/rehydrate").session(httpSession).param("aiResponse", "Hallo [PERSON_1] und [PERSON_99]"))
				.andExpect(status().isOk())
				.andExpect(view().name("index"))
				.andExpect(model().attributeExists("vm"));

		mockMvc.perform(post("/session/delete").session(httpSession))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashInfo", WorkbenchController.DELETED_SESSION_MESSAGE_DE));

		verify(deleteSessionUseCase).delete(sessionId);
		assertThat(httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID)).isNull();
	}

	@Test
	void forwardsSelectedPolicyProfileAndRendersGermanLabelsOnly() throws Exception {
		UUID sessionId = UUID.randomUUID();
		ProxySession session = new ProxySession(
				sessionId,
				"Max Mustermann A123456789",
				PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE,
				DetectionMode.DEMO,
				false,
				List.of(),
				List.of(),
				"[PERSON_1] [INSURANCE_ID_1]",
				Map.of("[PERSON_1]", "Max Mustermann"),
				Map.of(EntityType.INSURANCE_ID, 1, EntityType.IP_ADDRESS, 2),
				Instant.EPOCH,
				5L,
				0
		);
		when(analyzeTextUseCase.analyze(null, "Test", PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE))
				.thenReturn(session);
		when(reviewAndPseudonymizeUseCase.findSession(sessionId)).thenReturn(Optional.of(session));

		MockHttpSession httpSession = new MockHttpSession();
		mockMvc.perform(post("/analyze")
						.session(httpSession)
						.param("text", "Test")
						.param("policyProfile", "HEALTHCARE_CUSTOMER_SERVICE"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		verify(analyzeTextUseCase).analyze(null, "Test", PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);

		String html = mockMvc.perform(get("/").session(httpSession))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

		assertThat(html)
				.contains(PolicyProfile.GDPR_STANDARD.descriptionDe())
				.contains(PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE.descriptionDe())
				.contains(PolicyProfile.DEV_LOGS.descriptionDe())
				.contains(">Versicherten-Nr.</option>")
				.contains(">IP-Adresse</option>")
				.contains("Versicherten-Nr.: 1")
				.contains("IP-Adresse: 2")
				.doesNotContain(">INSURANCE_ID</option>")
				.doesNotContain(">IP_ADDRESS</option>")
				.doesNotContain("INSURANCE_ID: 1")
				.doesNotContain("IP_ADDRESS: 2");
	}

	@Test
	void analyzesUploadedPdfWithPolicySelectionAndIgnoresUnknownPolicy() throws Exception {
		UUID sessionId = UUID.randomUUID();
		ProxySession session = new ProxySession(
				sessionId,
				"Max Mustermann",
				PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE,
				DetectionMode.DEMO,
				false,
				List.of(),
				List.of(),
				null,
				Map.of(),
				Map.of(),
				Instant.EPOCH,
				10L,
				0
		);
		byte[] payload = "%PDF-1.4".getBytes(StandardCharsets.UTF_8);
		MockMultipartFile file = new MockMultipartFile(
				"file",
				"max-mustermann-gehaltsabrechnung-2026.pdf",
				"application/pdf",
				payload
		);
		when(analyzePdfUseCase.analyzePdf(null, payload, PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE))
				.thenReturn(new AnalyzePdfResult(session, false));
		when(analyzePdfUseCase.analyzePdf(null, payload, PolicyProfile.GDPR_STANDARD))
				.thenReturn(new AnalyzePdfResult(session, true));

		MockHttpSession httpSession = new MockHttpSession();
		MvcResult okResult = mockMvc.perform(multipart("/analyze/pdf")
						.file(file)
						.session(httpSession)
						.param("policyProfile", "HEALTHCARE_CUSTOMER_SERVICE"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attributeExists("flashSuccess"))
				.andReturn();
		assertThat(httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID))
				.isEqualTo(sessionId.toString());
		assertThat(okResult.getFlashMap().toString()).doesNotContain("max-mustermann");

		// Unknown policy falls back safely to GDPR_STANDARD; truncation warning is surfaced
		MockHttpSession secondSession = new MockHttpSession();
		MvcResult truncatedResult = mockMvc.perform(multipart("/analyze/pdf")
						.file(file)
						.session(secondSession)
						.param("policyProfile", "UNKNOWN_POLICY"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashWarning", WorkbenchController.PDF_TRUNCATED_WARNING_DE))
				.andReturn();

		verify(analyzePdfUseCase).analyzePdf(null, payload, PolicyProfile.GDPR_STANDARD);
		String renderedAfterRedirect = mockMvc.perform(get("/")
						.session(secondSession)
						.flashAttrs(truncatedResult.getFlashMap()))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(renderedAfterRedirect).contains("50.000 Zeichen");
	}

	@Test
	void mapsAllPdfErrorsAndOversizedUploadExceptionToGermanFlashWarning() throws Exception {
		MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
		mockMvc.perform(multipart("/analyze/pdf").file(emptyFile))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashWarning", WorkbenchController.PDF_EMPTY_MESSAGE_DE));

		byte[] payload = "%PDF-1.4".getBytes(StandardCharsets.UTF_8);
		MockMultipartFile file = new MockMultipartFile("file", "secret-doc.pdf", "application/pdf", payload);

		for (Map.Entry<PdfExtractionException.Reason, String> entry : Map.of(
				PdfExtractionException.Reason.EMPTY_FILE, WorkbenchController.PDF_EMPTY_MESSAGE_DE,
				PdfExtractionException.Reason.FILE_TOO_LARGE, WorkbenchController.PDF_TOO_LARGE_MESSAGE_DE,
				PdfExtractionException.Reason.TOO_MANY_PAGES, WorkbenchController.PDF_TOO_MANY_PAGES_MESSAGE_DE,
				PdfExtractionException.Reason.ENCRYPTED, WorkbenchController.PDF_ENCRYPTED_MESSAGE_DE,
				PdfExtractionException.Reason.INVALID_OR_CORRUPT, WorkbenchController.PDF_INVALID_MESSAGE_DE,
				PdfExtractionException.Reason.NO_EXTRACTABLE_TEXT, WorkbenchController.PDF_NO_TEXT_MESSAGE_DE
		).entrySet()) {
			doThrow(new PdfExtractionException(entry.getKey()))
					.when(analyzePdfUseCase).analyzePdf(null, payload, PolicyProfile.GDPR_STANDARD);
			mockMvc.perform(multipart("/analyze/pdf").file(file))
					.andExpect(status().is3xxRedirection())
					.andExpect(redirectedUrl("/"))
					.andExpect(flash().attribute("flashWarning", entry.getValue()));
		}

		// Verify MaxUploadSizeExceededException flash survives redirect and renders visibly on GET /
		doThrow(new MaxUploadSizeExceededException(AnalyzePdfUseCase.MAX_FILE_SIZE_BYTES))
				.when(analyzePdfUseCase).analyzePdf(null, payload, PolicyProfile.GDPR_STANDARD);
		MockHttpSession session = new MockHttpSession();
		MvcResult oversizedResult = mockMvc.perform(multipart("/analyze/pdf").file(file).session(session))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attribute("flashWarning", WorkbenchController.PDF_TOO_LARGE_MESSAGE_DE))
				.andReturn();

		String renderedHtml = mockMvc.perform(get("/")
						.session(session)
						.flashAttrs(oversizedResult.getFlashMap()))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(renderedHtml).contains(WorkbenchController.PDF_TOO_LARGE_MESSAGE_DE);
	}

	@Test
	void returnsHttp500WithoutLeakingExceptionDetailsOnUnexpectedFailure() throws Exception {
		UUID sessionId = UUID.randomUUID();
		MockHttpSession httpSession = new MockHttpSession();
		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, sessionId.toString());
		when(reviewAndPseudonymizeUseCase.findSession(sessionId))
				.thenThrow(new IllegalStateException("SECRET_STACK_DETAIL_99"));

		String body = mockMvc.perform(get("/").session(httpSession))
				.andExpect(status().isInternalServerError())
				.andExpect(view().name("error"))
				.andReturn()
				.getResponse()
				.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

		assertThat(body)
				.contains("Es ist ein unerwarteter Fehler aufgetreten.")
				.doesNotContain("SECRET_STACK_DETAIL_99")
				.doesNotContain("IllegalStateException");
	}
}
