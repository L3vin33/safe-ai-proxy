package de.safeaiproxy.application;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.domain.detection.DeterministicDetectionPipeline;
import de.safeaiproxy.domain.engine.SpanMerger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyzeTextUseCaseTest {

	private static final Instant FIXED_NOW = Instant.parse("2026-12-27T15:00:00Z");

	private InMemoryMapStore store;
	private InMemoryAuditRepo auditRepo;
	private Clock clock;
	private DeterministicDetectionPipeline pipeline;
	private SpanMerger merger;

	@BeforeEach
	void setUp() {
		store = new InMemoryMapStore();
		auditRepo = new InMemoryAuditRepo();
		clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
		pipeline = DeterministicDetectionPipeline.withDefaultDetectors();
		merger = new SpanMerger();
	}

	@Test
	void combinesDeterministicAndLlmSpansInHybridModeAndRecordsAuditMetadata() {
		String text = "Erika Beispiel erreichbar unter erika@example.org";
		LlmEntityDetector llm = (input, profile) -> LlmDetectionResult.hybrid(List.of(
				new TextSpan(0, 14, EntityType.PERSON, DetectionSource.LLM),
				new TextSpan(0, 5, EntityType.INSURANCE_ID, DetectionSource.LLM) // disabled in GDPR_STANDARD
		));
		AnalyzeTextUseCase useCase = new AnalyzeTextUseCase(pipeline, llm, store, merger, auditRepo, clock);

		ProxySession session = useCase.analyze(null, text, PolicyProfile.GDPR_STANDARD);

		assertThat(session.detectionMode()).isEqualTo(DetectionMode.HYBRID);
		assertThat(session.ollamaDegraded()).isFalse();
		assertThat(session.auditRecordId()).isNotNull();
		assertThat(session.manualAddedCount()).isZero();
		assertThat(session.detectedSpans())
				.containsExactly(
						new TextSpan(0, 14, EntityType.PERSON, DetectionSource.LLM),
						new TextSpan(32, 49, EntityType.EMAIL, DetectionSource.DETERMINISTIC)
				);
		assertThat(store.findById(session.id())).contains(session);

		AuditRecord audit = auditRepo.findById(session.auditRecordId()).orElseThrow();
		assertThat(audit.policyProfile()).isEqualTo(PolicyProfile.GDPR_STANDARD);
		assertThat(audit.detectionMode()).isEqualTo(DetectionMode.HYBRID);
		assertThat(audit.sourceType()).isEqualTo(AuditSourceType.TEXT);
		assertThat(audit.inputCharCount()).isEqualTo(text.length());
		assertThat(audit.detectedEntityCount()).isEqualTo(2);
		assertThat(audit.manualEditsCount()).isZero();
		assertThat(audit.entityCounts()).containsOnly(
				Map.entry(EntityType.PERSON, 1),
				Map.entry(EntityType.EMAIL, 1)
		);
		int sum = audit.entityCounts().values().stream().mapToInt(Integer::intValue).sum();
		assertThat(audit.detectedEntityCount()).isEqualTo(sum);
	}

	@Test
	void clampsNegativeDurationToZeroWhenClockMovesBackwards() {
		Clock backwardsClock = new SequenceClock(List.of(
				FIXED_NOW.plusMillis(50),
				FIXED_NOW
		));
		AnalyzeTextUseCase useCase = new AnalyzeTextUseCase(
				pipeline,
				(input, profile) -> LlmDetectionResult.disabled(),
				store,
				merger,
				auditRepo,
				backwardsClock
		);

		ProxySession session = useCase.analyze(null, "Mail: max@example.org", PolicyProfile.GDPR_STANDARD);
		AuditRecord audit = auditRepo.findById(session.auditRecordId()).orElseThrow();
		assertThat(audit.durationMs()).isZero();
	}

	@Test
	void recordsDemoModeWithoutDegradation() {
		LlmEntityDetector demo = (input, profile) -> LlmDetectionResult.demo(List.of());
		AnalyzeTextUseCase useCase = new AnalyzeTextUseCase(pipeline, demo, store, merger, auditRepo, clock);

		ProxySession session = useCase.analyze(null, "Mail: max@example.org", PolicyProfile.DEV_LOGS);

		assertThat(session.detectionMode()).isEqualTo(DetectionMode.DEMO);
		assertThat(session.ollamaDegraded()).isFalse();
		assertThat(session.policyProfile()).isEqualTo(PolicyProfile.DEV_LOGS);
		assertThat(session.detectedSpans()).hasSize(1);
	}

	@Test
	void degradesGracefullyOnDegradedResultOrRuntimeException() {
		String text = "Kontakt: max@example.org";

		AnalyzeTextUseCase degradedUseCase = new AnalyzeTextUseCase(
				pipeline,
				(input, profile) -> LlmDetectionResult.degradedFallback(),
				store,
				merger,
				auditRepo,
				clock
		);
		ProxySession degraded = degradedUseCase.analyze(null, text, PolicyProfile.GDPR_STANDARD);
		assertThat(degraded.detectionMode()).isEqualTo(DetectionMode.DETERMINISTIC);
		assertThat(degraded.ollamaDegraded()).isTrue();
		assertThat(degraded.detectedSpans()).hasSize(1);

		AnalyzeTextUseCase throwingUseCase = new AnalyzeTextUseCase(
				pipeline,
				(input, profile) -> {
					throw new IllegalStateException("Ollama down");
				},
				store,
				merger,
				auditRepo,
				clock
		);
		ProxySession fallback = throwingUseCase.analyze(null, text, PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE);
		assertThat(fallback.detectionMode()).isEqualTo(DetectionMode.DETERMINISTIC);
		assertThat(fallback.ollamaDegraded()).isTrue();
		assertThat(fallback.detectedSpans()).hasSize(1);
	}

	@Test
	void preservesSessionIdAndPlaceholderMappingAcrossMultipleAnalyses() {
		UUID existingId = UUID.randomUUID();
		Map<String, String> existingMapping = Map.of("[PERSON_1]", "Erika Beispiel");
		store.save(new ProxySession(
				existingId,
				"Erika Beispiel",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DEMO,
				false,
				List.of(),
				List.of(),
				"Pseudo",
				existingMapping,
				Map.of(EntityType.PERSON, 1),
				FIXED_NOW,
				99L,
				3
		));

		AnalyzeTextUseCase useCase = new AnalyzeTextUseCase(
				pipeline,
				(input, profile) -> LlmDetectionResult.disabled(),
				store,
				merger,
				auditRepo,
				clock
		);

		ProxySession updated = useCase.analyze(existingId, "Neu: max@example.org", PolicyProfile.GDPR_STANDARD);

		assertThat(updated.id()).isEqualTo(existingId);
		assertThat(updated.placeholderToOriginal()).containsExactlyEntriesOf(existingMapping);
		assertThat(updated.pseudonymizedText()).isNull();
		assertThat(updated.ollamaDegraded()).isFalse();
		assertThat(updated.auditRecordId()).isNotEqualTo(99L);
		assertThat(updated.manualAddedCount()).isZero();
	}

	@Test
	void createsNewSessionWhenExistingSessionIdIsExpiredOrUnknown() {
		UUID unknownId = UUID.randomUUID();
		AnalyzeTextUseCase useCase = new AnalyzeTextUseCase(
				pipeline,
				(input, profile) -> LlmDetectionResult.disabled(),
				store,
				merger,
				auditRepo,
				clock
		);

		ProxySession session = useCase.analyze(unknownId, "Hallo Welt", PolicyProfile.GDPR_STANDARD);

		assertThat(session.id()).isNotEqualTo(unknownId);
		assertThat(session.placeholderToOriginal()).isEmpty();
	}

	private static final class InMemoryMapStore implements SessionStore {
		private final Map<UUID, ProxySession> map = new HashMap<>();

		@Override
		public Optional<ProxySession> findById(UUID id) {
			return Optional.ofNullable(map.get(id));
		}

		@Override
		public void save(ProxySession session) {
			map.put(session.id(), session);
		}

		@Override
		public void deleteById(UUID id) {
			map.remove(id);
		}

		@Override
		public int size() {
			return map.size();
		}
	}

	private static final class InMemoryAuditRepo implements AuditLogRepository {
		private final Map<Long, AuditRecord> records = new LinkedHashMap<>();
		private long nextId = 1L;

		@Override
		public AuditRecord save(AuditRecord record) {
			long id = record.id() != null ? record.id() : nextId++;
			AuditRecord stored = new AuditRecord(
					id,
					record.createdAt(),
					record.policyProfile(),
					record.detectionMode(),
					record.sourceType(),
					record.inputCharCount(),
					record.detectedEntityCount(),
					record.manualEditsCount(),
					record.durationMs(),
					record.entityCounts()
			);
			records.put(id, stored);
			return stored;
		}

		@Override
		public Optional<AuditRecord> findById(long id) {
			return Optional.ofNullable(records.get(id));
		}

		@Override
		public List<AuditRecord> findAll(AuditFilter filter) {
			return List.copyOf(records.values());
		}

		@Override
		public long countAll() {
			return records.size();
		}
	}

	private static final class SequenceClock extends Clock {
		private final List<Instant> instants;
		private final AtomicInteger index = new AtomicInteger();

		private SequenceClock(List<Instant> instants) {
			this.instants = instants;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			int i = Math.min(index.getAndIncrement(), instants.size() - 1);
			return instants.get(i);
		}
	}
}
