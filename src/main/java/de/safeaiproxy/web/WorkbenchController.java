package de.safeaiproxy.web;

import de.safeaiproxy.application.AnalyzeTextUseCase;
import de.safeaiproxy.application.DeleteSessionUseCase;
import de.safeaiproxy.application.ManualSpanUpdateResult;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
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

	private final AnalyzeTextUseCase analyzeTextUseCase;
	private final ReviewAndPseudonymizeUseCase reviewAndPseudonymizeUseCase;
	private final RehydrateResponseUseCase rehydrateResponseUseCase;
	private final DeleteSessionUseCase deleteSessionUseCase;

	public WorkbenchController(
			AnalyzeTextUseCase analyzeTextUseCase,
			ReviewAndPseudonymizeUseCase reviewAndPseudonymizeUseCase,
			RehydrateResponseUseCase rehydrateResponseUseCase,
			DeleteSessionUseCase deleteSessionUseCase
	) {
		this.analyzeTextUseCase = Objects.requireNonNull(analyzeTextUseCase, "analyzeTextUseCase must not be null");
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
		model.addAttribute("vm", buildViewModel(session, null));
		model.addAttribute("entityTypes", EntityType.values());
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
			model.addAttribute("vm", buildViewModel(existing, null));
			model.addAttribute("entityTypes", EntityType.values());
			return "index";
		}

		UUID existingId = extractSessionId(request.getSession(false));
		ProxySession session = analyzeTextUseCase.analyze(existingId, analyzeForm.getText(), DEFAULT_POLICY);
		request.getSession(true).setAttribute(SESSION_ATTR_PROXY_ID, session.id().toString());
		return "redirect:/";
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
			model.addAttribute("vm", buildViewModel(existing, null));
			model.addAttribute("entityTypes", EntityType.values());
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
			model.addAttribute("vm", buildViewModel(existing, null));
			model.addAttribute("entityTypes", EntityType.values());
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
			model.addAttribute("vm", buildViewModel(session, result));
			model.addAttribute("entityTypes", EntityType.values());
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
			session.ifPresent(s -> form.setText(s.originalText()));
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

	static String entityTypeLabelDe(EntityType type) {
		return switch (type) {
			case PERSON -> "Person";
			case ORGANIZATION -> "Organisation";
			case LOCATION -> "Ort";
			case EMAIL -> "E-Mail";
			case IBAN -> "IBAN";
			case PHONE -> "Telefon";
			case IP_ADDRESS -> "IP-Adresse";
			case SECRET -> "Geheimnis / Token";
			case INSURANCE_ID -> "Versicherten-Nr.";
		};
	}

	static String sourceLabelDe(DetectionSource source) {
		return switch (source) {
			case MANUAL -> "Manuell";
			case DETERMINISTIC -> "Regel";
			case LLM -> "KI-Modell";
		};
	}
}
