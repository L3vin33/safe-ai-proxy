package de.safeaiproxy.web;

import de.safeaiproxy.application.AnalyzePdfResult;
import de.safeaiproxy.application.AnalyzePdfUseCase;
import de.safeaiproxy.application.AnalyzeTextUseCase;
import de.safeaiproxy.application.DeleteSessionUseCase;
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
import de.safeaiproxy.web.dto.ManualSpanForm;
import de.safeaiproxy.web.dto.PseudonymizeForm;
import de.safeaiproxy.web.dto.RehydrateForm;
import de.safeaiproxy.web.dto.SpanViewItem;
import de.safeaiproxy.web.dto.WorkbenchViewModel;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring MVC controller orchestrating the human-in-the-loop SafeAIProxy workflow.
 * Stores exclusively an opaque UUID inside {@link HttpSession}; all plaintext and pseudonym
 * mappings stay strictly in the RAM session store.
 */
@Controller
public class WorkbenchController {

	public static final String SESSION_ATTR_PROXY_ID = "safeaiproxy.sessionId";
	public static final PolicyProfile DEFAULT_POLICY = PolicyProfile.GDPR_STANDARD;

	static final String EXPIRED_SESSION_MESSAGE_DE =
			"Ihre Sitzung ist abgelaufen oder nicht mehr vorhanden. Bitte analysieren Sie Ihren Text erneut.";
	static final String DELETED_SESSION_MESSAGE_DE =
			"Sitzung und alle Zuordnungen wurden sofort aus dem RAM gelöscht.";
	static final String MANUAL_TERM_NOT_FOUND_MESSAGE_DE =
			"Der angegebene Begriff wurde im Originaltext nicht gefunden.";
	static final String PDF_EMPTY_MESSAGE_DE =
			"Bitte wählen Sie eine PDF-Datei zum Hochladen aus.";
	static final String PDF_TOO_LARGE_MESSAGE_DE =
			"Die PDF-Datei überschreitet die maximale Größe von 10 MB.";
	static final String PDF_TOO_MANY_PAGES_MESSAGE_DE =
			"Die PDF-Datei überschreitet das Limit von maximal 50 Seiten.";
	static final String PDF_ENCRYPTED_MESSAGE_DE =
			"Passwortgeschützte oder verschlüsselte PDF-Dateien werden nicht unterstützt.";
	static final String PDF_INVALID_MESSAGE_DE =
			"Die hochgeladene Datei ist kein gültiges oder lesbares PDF.";
	static final String PDF_NO_TEXT_MESSAGE_DE =
			"Aus der PDF-Datei konnte kein Text extrahiert werden (z. B. reiner Bild-Scan).";
	static final String PDF_TRUNCATED_WARNING_DE =
			"Hinweis: Der extrahierte PDF-Text überschritt das Limit von 50.000 Zeichen und wurde gekürzt. Der abgeschnittene Teil wurde nicht geprüft oder pseudonymisiert.";

	private final AnalyzeTextUseCase analyzeTextUseCase;
	private final AnalyzePdfUseCase analyzePdfUseCase;
	private final ReviewAndPseudonymizeUseCase reviewAndPseudonymizeUseCase;
	private final RehydrateResponseUseCase rehydrateResponseUseCase;
	private final DeleteSessionUseCase deleteSessionUseCase;

	public WorkbenchController(
			AnalyzeTextUseCase analyzeTextUseCase,
			AnalyzePdfUseCase analyzePdfUseCase,
			ReviewAndPseudonymizeUseCase reviewAndPseudonymizeUseCase,
			RehydrateResponseUseCase rehydrateResponseUseCase,
			DeleteSessionUseCase deleteSessionUseCase
	) {
		this.analyzeTextUseCase = Objects.requireNonNull(analyzeTextUseCase, "analyzeTextUseCase must not be null");
		this.analyzePdfUseCase = Objects.requireNonNull(analyzePdfUseCase, "analyzePdfUseCase must not be null");
		this.reviewAndPseudonymizeUseCase = Objects.requireNonNull(
				reviewAndPseudonymizeUseCase,
				"reviewAndPseudonymizeUseCase must not be null"
		);
		this.rehydrateResponseUseCase = Objects.requireNonNull(
				rehydrateResponseUseCase,
				"rehydrateResponseUseCase must not be null"
		);
		this.deleteSessionUseCase = Objects.requireNonNull(deleteSessionUseCase, "deleteSessionUseCase must not be null");
	}

	@GetMapping("/")
	public String index(HttpServletRequest request, Model model) {
		Optional<ProxySession> session = loadActiveSession(request, true);
		ensureDefaultForms(model, session);
		addCommonModelAttributes(model, session, null);
		return "index";
	}

	@PostMapping("/analyze")
	public String analyze(
			@Valid @ModelAttribute("analyzeForm") AnalyzeTextForm analyzeForm,
			BindingResult bindingResult,
			HttpServletRequest request,
			Model model
	) {
		if (bindingResult.hasErrors()) {
			Optional<ProxySession> existing = loadActiveSession(request, true);
			ensureDefaultForms(model, existing);
			addCommonModelAttributes(model, existing, null);
			return "index";
		}

		UUID existingId = extractSessionId(request.getSession(false));
		PolicyProfile selectedPolicy = analyzeForm.getPolicyProfile() != null
				? analyzeForm.getPolicyProfile()
				: DEFAULT_POLICY;
		ProxySession session = analyzeTextUseCase.analyze(existingId, analyzeForm.getText(), selectedPolicy);
		request.getSession(true).setAttribute(SESSION_ATTR_PROXY_ID, session.id().toString());
		return "redirect:/";
	}

	@PostMapping("/analyze/pdf")
	public String analyzePdf(
			@RequestParam(value = "file", required = false) MultipartFile file,
			@RequestParam(value = "policyProfile", required = false) String rawPolicyProfile,
			HttpServletRequest request,
			RedirectAttributes redirectAttributes
	) {
		if (file == null || file.isEmpty()) {
			redirectAttributes.addFlashAttribute("flashWarning", PDF_EMPTY_MESSAGE_DE);
			return "redirect:/";
		}
		if (file.getSize() > AnalyzePdfUseCase.MAX_FILE_SIZE_BYTES) {
			redirectAttributes.addFlashAttribute("flashWarning", PDF_TOO_LARGE_MESSAGE_DE);
			return "redirect:/";
		}

		byte[] pdfBytes;
		try {
			pdfBytes = file.getBytes();
		} catch (IOException ex) {
			redirectAttributes.addFlashAttribute("flashWarning", PDF_INVALID_MESSAGE_DE);
			return "redirect:/";
		}

		PolicyProfile selectedPolicy = parsePolicyOrDefault(rawPolicyProfile);
		UUID existingId = extractSessionId(request.getSession(false));
		try {
			AnalyzePdfResult result = analyzePdfUseCase.analyzePdf(existingId, pdfBytes, selectedPolicy);
			request.getSession(true).setAttribute(SESSION_ATTR_PROXY_ID, result.session().id().toString());
			if (result.textTruncated()) {
				redirectAttributes.addFlashAttribute("flashWarning", PDF_TRUNCATED_WARNING_DE);
			} else {
				redirectAttributes.addFlashAttribute("flashSuccess", "PDF erfolgreich im RAM analysiert.");
			}
			return "redirect:/";
		} catch (PdfExtractionException ex) {
			redirectAttributes.addFlashAttribute("flashWarning", mapPdfErrorDe(ex.reason()));
			return "redirect:/";
		}
	}

	private static PolicyProfile parsePolicyOrDefault(String rawPolicyProfile) {
		if (rawPolicyProfile == null || rawPolicyProfile.isBlank()) {
			return DEFAULT_POLICY;
		}
		try {
			return PolicyProfile.valueOf(rawPolicyProfile.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return DEFAULT_POLICY;
		}
	}

	private static String mapPdfErrorDe(PdfExtractionException.Reason reason) {
		return switch (reason) {
			case EMPTY_FILE -> PDF_EMPTY_MESSAGE_DE;
			case FILE_TOO_LARGE -> PDF_TOO_LARGE_MESSAGE_DE;
			case TOO_MANY_PAGES -> PDF_TOO_MANY_PAGES_MESSAGE_DE;
			case ENCRYPTED -> PDF_ENCRYPTED_MESSAGE_DE;
			case INVALID_OR_CORRUPT -> PDF_INVALID_MESSAGE_DE;
			case NO_EXTRACTABLE_TEXT -> PDF_NO_TEXT_MESSAGE_DE;
		};
	}

	@PostMapping("/spans/manual")
	public String addManualSpan(
			@Valid @ModelAttribute("manualSpanForm") ManualSpanForm manualSpanForm,
			BindingResult bindingResult,
			HttpServletRequest request,
			RedirectAttributes redirectAttributes,
			Model model
	) {
		if (bindingResult.hasErrors()) {
			Optional<ProxySession> existing = loadActiveSession(request, true);
			ensureDefaultForms(model, existing);
			addCommonModelAttributes(model, existing, null);
			return "index";
		}

		UUID sessionId = extractSessionId(request.getSession(false));
		if (sessionId == null) {
			return redirectExpiredSession(request, redirectAttributes);
		}

		try {
			ManualSpanUpdateResult result = reviewAndPseudonymizeUseCase.addManualSpans(
					sessionId,
					manualSpanForm.getTerm(),
					manualSpanForm.getEntityType(),
					manualSpanForm.isMatchAllOccurrences()
			);
			if (result.addedCount() == 0) {
				redirectAttributes.addFlashAttribute("flashInfo", MANUAL_TERM_NOT_FOUND_MESSAGE_DE);
			} else {
				redirectAttributes.addFlashAttribute(
						"flashSuccess",
						"Manuelle Markierung hinzugefügt (" + result.addedCount() + " Treffer)."
				);
			}
			return "redirect:/";
		} catch (SessionNotFoundException ex) {
			return redirectExpiredSession(request, redirectAttributes);
		}
	}

	@PostMapping("/pseudonymize")
	public String pseudonymize(
			@ModelAttribute("pseudonymizeForm") PseudonymizeForm pseudonymizeForm,
			HttpServletRequest request,
			RedirectAttributes redirectAttributes
	) {
		UUID sessionId = extractSessionId(request.getSession(false));
		if (sessionId == null) {
			return redirectExpiredSession(request, redirectAttributes);
		}

		try {
			reviewAndPseudonymizeUseCase.pseudonymize(sessionId, pseudonymizeForm.getSelectedSpanIndices());
			return "redirect:/";
		} catch (SessionNotFoundException ex) {
			return redirectExpiredSession(request, redirectAttributes);
		}
	}

	@PostMapping("/rehydrate")
	public String rehydrate(
			@Valid @ModelAttribute("rehydrateForm") RehydrateForm rehydrateForm,
			BindingResult bindingResult,
			HttpServletRequest request,
			RedirectAttributes redirectAttributes,
			Model model
	) {
		if (bindingResult.hasErrors()) {
			Optional<ProxySession> existing = loadActiveSession(request, true);
			ensureDefaultForms(model, existing);
			addCommonModelAttributes(model, existing, null);
			return "index";
		}

		UUID sessionId = extractSessionId(request.getSession(false));
		if (sessionId == null) {
			return redirectExpiredSession(request, redirectAttributes);
		}

		try {
			RehydrationResult result = rehydrateResponseUseCase.rehydrate(sessionId, rehydrateForm.getAiResponse());
			Optional<ProxySession> session = reviewAndPseudonymizeUseCase.findSession(sessionId);
			ensureDefaultForms(model, session);
			addCommonModelAttributes(model, session, result);
			return "index";
		} catch (SessionNotFoundException ex) {
			return redirectExpiredSession(request, redirectAttributes);
		}
	}

	@PostMapping("/session/delete")
	public String deleteSession(HttpServletRequest request, RedirectAttributes redirectAttributes) {
		HttpSession httpSession = request.getSession(false);
		UUID sessionId = extractSessionId(httpSession);
		deleteSessionUseCase.delete(sessionId);
		if (httpSession != null) {
			httpSession.removeAttribute(SESSION_ATTR_PROXY_ID);
		}
		redirectAttributes.addFlashAttribute("flashInfo", DELETED_SESSION_MESSAGE_DE);
		return "redirect:/";
	}

	private String redirectExpiredSession(HttpServletRequest request, RedirectAttributes redirectAttributes) {
		HttpSession httpSession = request.getSession(false);
		if (httpSession != null) {
			httpSession.removeAttribute(SESSION_ATTR_PROXY_ID);
		}
		redirectAttributes.addFlashAttribute("flashWarning", EXPIRED_SESSION_MESSAGE_DE);
		return "redirect:/";
	}

	private Optional<ProxySession> loadActiveSession(HttpServletRequest request, boolean clearIfExpired) {
		HttpSession httpSession = request.getSession(false);
		UUID sessionId = extractSessionId(httpSession);
		if (sessionId == null) {
			return Optional.empty();
		}
		Optional<ProxySession> session = reviewAndPseudonymizeUseCase.findSession(sessionId);
		if (session.isEmpty() && clearIfExpired && httpSession != null) {
			httpSession.removeAttribute(SESSION_ATTR_PROXY_ID);
		}
		return session;
	}

	private static UUID extractSessionId(HttpSession httpSession) {
		if (httpSession == null) {
			return null;
		}
		Object raw = httpSession.getAttribute(SESSION_ATTR_PROXY_ID);
		if (!(raw instanceof String value) || value.isBlank()) {
			return null;
		}
		try {
			return UUID.fromString(value);
		} catch (IllegalArgumentException ex) {
			httpSession.removeAttribute(SESSION_ATTR_PROXY_ID);
			return null;
		}
	}

	private static void ensureDefaultForms(Model model, Optional<ProxySession> session) {
		if (!model.containsAttribute("analyzeForm")) {
			AnalyzeTextForm form = new AnalyzeTextForm();
			session.ifPresent(s -> {
				form.setText(s.originalText());
				form.setPolicyProfile(s.policyProfile());
			});
			model.addAttribute("analyzeForm", form);
		}
		if (!model.containsAttribute("manualSpanForm")) {
			model.addAttribute("manualSpanForm", new ManualSpanForm());
		}
		if (!model.containsAttribute("pseudonymizeForm")) {
			PseudonymizeForm form = new PseudonymizeForm();
			session.ifPresent(s -> {
				List<Integer> selected = new ArrayList<>();
				for (int i = 0; i < s.detectedSpans().size(); i++) {
					if (s.activeSpans().contains(s.detectedSpans().get(i))) {
						selected.add(i);
					}
				}
				form.setSelectedSpanIndices(selected);
			});
			model.addAttribute("pseudonymizeForm", form);
		}
		if (!model.containsAttribute("rehydrateForm")) {
			model.addAttribute("rehydrateForm", new RehydrateForm());
		}
	}

	private static WorkbenchViewModel buildViewModel(
			Optional<ProxySession> sessionOpt,
			RehydrationResult rehydrationResult
	) {
		if (sessionOpt.isEmpty()) {
			return WorkbenchViewModel.empty(DEFAULT_POLICY);
		}
		ProxySession session = sessionOpt.get();
		List<SpanViewItem> items = new ArrayList<>(session.detectedSpans().size());
		for (int i = 0; i < session.detectedSpans().size(); i++) {
			TextSpan span = session.detectedSpans().get(i);
			items.add(new SpanViewItem(
					i,
					span.extractFrom(session.originalText()),
					span.entityType(),
					entityTypeLabelDe(span.entityType()),
					span.source(),
					sourceLabelDe(span.source()),
					span.start(),
					span.end(),
					session.activeSpans().contains(span)
			));
		}

		Map<EntityType, Integer> sortedCounts = new EnumMap<>(EntityType.class);
		sortedCounts.putAll(session.entityCounts());

		return new WorkbenchViewModel(
				session.policyProfile(),
				session.policyProfile().displayNameDe(),
				true,
				session.detectionMode(),
				session.detectionMode().displayNameDe(),
				session.ollamaDegraded(),
				session.originalText(),
				items,
				session.pseudonymizedText(),
				sortedCounts,
				session.placeholderToOriginal().size(),
				rehydrationResult
		);
	}

	private static void addCommonModelAttributes(
			Model model,
			Optional<ProxySession> session,
			RehydrationResult rehydrationResult
	) {
		model.addAttribute("vm", buildViewModel(session, rehydrationResult));
		model.addAttribute("entityTypes", EntityType.values());
		model.addAttribute("entityTypeLabels", UiLabels.allEntityTypeLabelsDe());
		model.addAttribute("policyProfiles", PolicyProfile.values());
		model.addAttribute("policyTypeSummaries", UiLabels.allPolicyTypeSummariesDe());
	}

	static String entityTypeLabelDe(EntityType type) {
		return UiLabels.entityTypeLabelDe(type);
	}

	static String sourceLabelDe(DetectionSource source) {
		return UiLabels.sourceLabelDe(source);
	}
}
