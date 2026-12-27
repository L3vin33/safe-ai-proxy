package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.domain.detection.DeterministicDetectionPipeline;
import de.safeaiproxy.domain.engine.SpanMerger;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Use case executing deterministic + optional LLM detection, merging overlapping spans,
 * persisting zero-plaintext audit metadata, and storing the result in the RAM session store.
 */
public final class AnalyzeTextUseCase {

	private final DeterministicDetectionPipeline deterministicPipeline;
	private final LlmEntityDetector llmEntityDetector;
	private final SessionStore sessionStore;
	private final SpanMerger spanMerger;
	private final AuditLogRepository auditLogRepository;
	private final Clock clock;

	public AnalyzeTextUseCase(
			DeterministicDetectionPipeline deterministicPipeline,
			LlmEntityDetector llmEntityDetector,
			SessionStore sessionStore,
			SpanMerger spanMerger,
			AuditLogRepository auditLogRepository,
			Clock clock
	) {
		this.deterministicPipeline = Objects.requireNonNull(deterministicPipeline, "deterministicPipeline must not be null");
		this.llmEntityDetector = Objects.requireNonNull(llmEntityDetector, "llmEntityDetector must not be null");
		this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore must not be null");
		this.spanMerger = Objects.requireNonNull(spanMerger, "spanMerger must not be null");
		this.auditLogRepository = Objects.requireNonNull(auditLogRepository, "auditLogRepository must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	/**
	 * Analyzes {@code text} under {@code policyProfile}. If {@code existingSessionId} references
	 * an active session, its ID and existing {@code placeholderToOriginal} mapping are preserved
	 * for multi-turn pseudonym consistency. A new metadata-only audit entry is recorded per analysis.
	 *
	 * @param existingSessionId optional existing session ID (nullable)
	 * @param text input text to analyze
	 * @param policyProfile active policy profile
	 * @return stored {@link ProxySession} ready for human-in-the-loop review
	 */
	public ProxySession analyze(UUID existingSessionId, String text, PolicyProfile policyProfile) {
		return analyze(existingSessionId, text, policyProfile, AuditSourceType.TEXT);
	}

	/**
	 * Analyzes {@code text} under {@code policyProfile} and persists metadata under {@code sourceType}.
	 *
	 * @param existingSessionId optional existing session ID (nullable)
	 * @param text input text to analyze
	 * @param policyProfile active policy profile
	 * @param sourceType input source type recorded in the zero-plaintext audit log
	 * @return stored {@link ProxySession} ready for human-in-the-loop review
	 */
	public ProxySession analyze(
			UUID existingSessionId,
			String text,
			PolicyProfile policyProfile,
			AuditSourceType sourceType
	) {
		Objects.requireNonNull(text, "text must not be null");
		Objects.requireNonNull(policyProfile, "policyProfile must not be null");
		Objects.requireNonNull(sourceType, "sourceType must not be null");

		Optional<ProxySession> existing = existingSessionId == null
				? Optional.empty()
				: sessionStore.findById(existingSessionId);

		UUID sessionId = existing.map(ProxySession::id).orElseGet(UUID::randomUUID);
		Map<String, String> existingMapping = existing
				.map(ProxySession::placeholderToOriginal)
				.orElseGet(Map::of);

		Instant startedAt = clock.instant();
		List<TextSpan> combined = new ArrayList<>(deterministicPipeline.detect(text, policyProfile));
		LlmDetectionResult llmResult = invokeLlmSafely(text, policyProfile);

		for (TextSpan span : llmResult.spans()) {
			if (span != null
					&& policyProfile.supports(span.entityType())
					&& span.start() >= 0
					&& span.end() <= text.length()
					&& span.start() < span.end()) {
				combined.add(span);
			}
		}

		List<TextSpan> merged = spanMerger.merge(combined, text.length());
		Instant finishedAt = clock.instant();
		long durationMs = Math.max(0L, Duration.between(startedAt, finishedAt).toMillis());
		Map<EntityType, Integer> entityCounts = AuditRecord.countByEntityType(merged);

		AuditRecord savedAudit = auditLogRepository.save(new AuditRecord(
				null,
				finishedAt,
				policyProfile,
				llmResult.mode(),
				sourceType,
				text.length(),
				merged.size(),
				0,
				durationMs,
				entityCounts
		));

		ProxySession session = new ProxySession(
				sessionId,
				text,
				policyProfile,
				llmResult.mode(),
				llmResult.degraded(),
				merged,
				merged,
				null,
				existingMapping,
				Map.of(),
				finishedAt,
				savedAudit.id(),
				0
		);
		sessionStore.save(session);
		return session;
	}

	private LlmDetectionResult invokeLlmSafely(String text, PolicyProfile policyProfile) {
		try {
			LlmDetectionResult result = llmEntityDetector.detect(text, policyProfile);
			return result == null ? LlmDetectionResult.degradedFallback() : result;
		} catch (RuntimeException ex) {
			return LlmDetectionResult.degradedFallback();
		}
	}
}
