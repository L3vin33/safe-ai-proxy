package de.safeaiproxy.application;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.domain.engine.PseudonymizationResult;
import de.safeaiproxy.domain.engine.Pseudonymizer;
import de.safeaiproxy.domain.engine.SpanMerger;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Use case handling human-in-the-loop review (adding {@code MANUAL} spans, selecting detected spans)
 * and executing consistent session-scoped pseudonymization.
 */
public final class ReviewAndPseudonymizeUseCase {

	private final SessionStore sessionStore;
	private final SpanMerger spanMerger;
	private final Pseudonymizer pseudonymizer;
	private final Clock clock;

	public ReviewAndPseudonymizeUseCase(
			SessionStore sessionStore,
			SpanMerger spanMerger,
			Pseudonymizer pseudonymizer,
			Clock clock
	) {
		this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore must not be null");
		this.spanMerger = Objects.requireNonNull(spanMerger, "spanMerger must not be null");
		this.pseudonymizer = Objects.requireNonNull(pseudonymizer, "pseudonymizer must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	/**
	 * Looks up an active session by ID.
	 *
	 * @param sessionId opaque session ID (nullable)
	 * @return active session if found and not expired
	 */
	public Optional<ProxySession> findSession(UUID sessionId) {
		if (sessionId == null) {
			return Optional.empty();
		}
		return sessionStore.findById(sessionId);
	}

	/**
	 * Adds one or all exact non-overlapping occurrences of {@code term} as {@link DetectionSource#MANUAL}
	 * spans and re-merges them so manual spans override lower-priority detections.
	 *
	 * @param sessionId active session ID
	 * @param term exact text fragment to mark
	 * @param entityType entity type assigned to the manual span(s)
	 * @param matchAllOccurrences whether to mark all occurrences or only the first match
	 * @return update result containing the session and count of newly matched occurrences
	 * @throws SessionNotFoundException if the session does not exist or has expired
	 */
	public ManualSpanUpdateResult addManualSpans(
			UUID sessionId,
			String term,
			EntityType entityType,
			boolean matchAllOccurrences
	) {
		if (term == null || term.isBlank()) {
			throw new IllegalArgumentException("term must not be blank");
		}
		Objects.requireNonNull(entityType, "entityType must not be null");

		ProxySession session = requireSession(sessionId);
		String originalText = session.originalText();
		List<TextSpan> newManualSpans = new ArrayList<>();

		int searchFrom = 0;
		while (searchFrom <= originalText.length() - term.length()) {
			int idx = originalText.indexOf(term, searchFrom);
			if (idx < 0) {
				break;
			}
			newManualSpans.add(new TextSpan(idx, idx + term.length(), entityType, DetectionSource.MANUAL));
			if (!matchAllOccurrences) {
				break;
			}
			searchFrom = idx + term.length();
		}

		if (newManualSpans.isEmpty()) {
			return new ManualSpanUpdateResult(session, 0);
		}

		List<TextSpan> combined = new ArrayList<>(session.detectedSpans());
		combined.addAll(newManualSpans);
		List<TextSpan> merged = spanMerger.merge(combined, originalText.length());

		ProxySession updated = session.withDetectedSpans(merged, clock.instant());
		sessionStore.save(updated);
		return new ManualSpanUpdateResult(updated, newManualSpans.size());
	}

	/**
	 * Pseudonymizes the session's original text using only the selected indices of
	 * {@link ProxySession#detectedSpans()}, preserving existing mappings for multi-turn consistency.
	 *
	 * @param sessionId active session ID
	 * @param selectedSpanIndices indices selected in the review UI (nullable; null means none)
	 * @return updated session containing pseudonymized output and cumulative mapping
	 * @throws SessionNotFoundException if the session does not exist or has expired
	 */
	public ProxySession pseudonymize(UUID sessionId, List<Integer> selectedSpanIndices) {
		ProxySession session = requireSession(sessionId);
		List<TextSpan> detected = session.detectedSpans();

		Set<Integer> validIndices = new TreeSet<>();
		if (selectedSpanIndices != null) {
			for (Integer idx : selectedSpanIndices) {
				if (idx != null && idx >= 0 && idx < detected.size()) {
					validIndices.add(idx);
				}
			}
		}

		List<TextSpan> selectedSpans = new ArrayList<>(validIndices.size());
		for (int idx : validIndices) {
			selectedSpans.add(detected.get(idx));
		}

		List<TextSpan> mergedSelected = spanMerger.merge(selectedSpans, session.originalText().length());
		PseudonymizationResult result = pseudonymizer.pseudonymize(
				session.originalText(),
				mergedSelected,
				session.placeholderToOriginal()
		);

		ProxySession updated = session.withPseudonymizationResult(
				mergedSelected,
				result.pseudonymizedText(),
				result.placeholderToOriginal(),
				result.entityCounts(),
				clock.instant()
		);
		sessionStore.save(updated);
		return updated;
	}

	private ProxySession requireSession(UUID sessionId) {
		return findSession(sessionId).orElseThrow(SessionNotFoundException::new);
	}
}
