package de.safeaiproxy.application;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.TextSpan;
import de.safeaiproxy.domain.detection.DeterministicDetectionPipeline;
import de.safeaiproxy.domain.engine.Pseudonymizer;
import de.safeaiproxy.domain.engine.SpanMerger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewAndPseudonymizeUseCaseTest {

	private static final Instant FIXED_NOW = Instant.parse("2026-12-27T15:00:00Z");

	private TestStore store;
	private InMemoryAuditRepo auditRepo;
	private ReviewAndPseudonymizeUseCase reviewUseCase;
	private AnalyzeTextUseCase analyzeUseCase;

	@BeforeEach
	void setUp() {
		store = new TestStore();
		auditRepo = new InMemoryAuditRepo();
		Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
		SpanMerger merger = new SpanMerger();
		reviewUseCase = new ReviewAndPseudonymizeUseCase(store, merger, new Pseudonymizer(), auditRepo, clock);
		analyzeUseCase = new AnalyzeTextUseCase(
				DeterministicDetectionPipeline.withDefaultDetectors(),
				(text, profile) -> LlmDetectionResult.disabled(),
				store,
				merger,
				auditRepo,
				clock
		);
	}

	@Test
	void addsManualSpansIdempotentlyAndKeepsAuditCountsConsistent() {
		String text = "Projekt Orion mit Mail erika@example.org und Projekt Orion.";
		ProxySession session = analyzeUseCase.analyze(null, text, PolicyProfile.GDPR_STANDARD);

		ManualSpanUpdateResult notFound = reviewUseCase.addManualSpans(
				session.id(),
				"Unbekannt",
				EntityType.ORGANIZATION,
				true
		);
		assertThat(notFound.addedCount()).isZero();

		ManualSpanUpdateResult single = reviewUseCase.addManualSpans(
				session.id(),
				"Projekt Orion",
				EntityType.ORGANIZATION,
				false
		);
		assertThat(single.addedCount()).isEqualTo(1);
		assertThat(single.session().manualAddedCount()).isEqualTo(1);
		assertThat(single.session().detectedSpans())
				.anyMatch(s -> s.entityType() == EntityType.ORGANIZATION && s.source() == DetectionSource.MANUAL);

		// Duplicate submission of the exact same single manual span must NOT increment manualAddedCount
		ManualSpanUpdateResult duplicateSingle = reviewUseCase.addManualSpans(
				session.id(),
				"Projekt Orion",
				EntityType.ORGANIZATION,
				false
		);
		assertThat(duplicateSingle.addedCount()).isEqualTo(1);
		assertThat(duplicateSingle.session().manualAddedCount()).isEqualTo(1);

		ManualSpanUpdateResult all = reviewUseCase.addManualSpans(
				session.id(),
				"Projekt Orion",
				EntityType.ORGANIZATION,
				true
		);
		assertThat(all.addedCount()).isEqualTo(2);
		assertThat(all.session().manualAddedCount()).isEqualTo(2);
		long manualCount = all.session().detectedSpans().stream()
				.filter(s -> s.source() == DetectionSource.MANUAL)
				.count();
		assertThat(manualCount).isEqualTo(2);

		// Override deterministic email span with MANUAL PERSON
		ManualSpanUpdateResult override = reviewUseCase.addManualSpans(
				session.id(),
				"erika@example.org",
				EntityType.PERSON,
				true
		);
		assertThat(override.addedCount()).isEqualTo(1);
		assertThat(override.session().manualAddedCount()).isEqualTo(3);
		assertThat(override.session().detectedSpans())
				.anyMatch(s -> s.extractFrom(text).equals("erika@example.org")
						&& s.entityType() == EntityType.PERSON
						&& s.source() == DetectionSource.MANUAL);

		AuditRecord afterManual = auditRepo.findById(session.auditRecordId()).orElseThrow();
		assertThat(afterManual.manualEditsCount()).isEqualTo(3);
		assertAuditCountConsistency(afterManual);
	}

	@Test
	void pseudonymizesOnlySelectedValidIndicesIsIdempotentAndKeepsMultiTurnConsistency() {
		String text = "Mail 1: max@example.org und Mail 2: erika@example.org";
		ProxySession session = analyzeUseCase.analyze(null, text, PolicyProfile.GDPR_STANDARD);

		// Select only index 0 (deselecting 1), include invalid/out-of-bounds/null indices
		ProxySession firstPass = reviewUseCase.pseudonymize(session.id(), Arrays.asList(0, -1, 99, null));
		assertThat(firstPass.pseudonymizedText())
				.contains("[EMAIL_1]")
				.contains("erika@example.org");
		assertThat(firstPass.placeholderToOriginal()).containsEntry("[EMAIL_1]", "max@example.org");

		AuditRecord auditAfterFirst = auditRepo.findById(session.auditRecordId()).orElseThrow();
		assertThat(auditAfterFirst.detectedEntityCount()).isEqualTo(1);
		assertThat(auditAfterFirst.manualEditsCount()).isEqualTo(1);
		assertAuditCountConsistency(auditAfterFirst);

		// Repeated pseudonymize with same selection must NOT double-count manual edits
		reviewUseCase.pseudonymize(session.id(), List.of(0));
		AuditRecord auditAfterRepeat = auditRepo.findById(session.auditRecordId()).orElseThrow();
		assertThat(auditAfterRepeat.manualEditsCount()).isEqualTo(1);
		assertAuditCountConsistency(auditAfterRepeat);

		// Second analyze in the same session retains mapping for max@example.org
		String secondText = "Folge-Mail von erika@example.org und max@example.org";
		ProxySession secondSession = analyzeUseCase.analyze(session.id(), secondText, PolicyProfile.GDPR_STANDARD);
		ProxySession secondPass = reviewUseCase.pseudonymize(secondSession.id(), List.of(0, 1));

		assertThat(secondPass.placeholderToOriginal())
				.containsEntry("[EMAIL_1]", "max@example.org")
				.containsEntry("[EMAIL_2]", "erika@example.org");
		assertThat(secondPass.pseudonymizedText())
				.isEqualTo("Folge-Mail von [EMAIL_2] und [EMAIL_1]");

		AuditRecord secondAudit = auditRepo.findById(secondSession.auditRecordId()).orElseThrow();
		assertThat(secondAudit.detectedEntityCount()).isEqualTo(2);
		assertThat(secondAudit.manualEditsCount()).isZero();
		assertAuditCountConsistency(secondAudit);
	}

	@Test
	void resubmittingIdenticalManualSpanPreservesPseudonymizedStateAndAuditRecord() {
		String text = "Projekt Orion mit Mail erika@example.org.";
		ProxySession session = analyzeUseCase.analyze(null, text, PolicyProfile.GDPR_STANDARD);

		ManualSpanUpdateResult firstManual = reviewUseCase.addManualSpans(
				session.id(),
				"Projekt Orion",
				EntityType.ORGANIZATION,
				false
		);
		assertThat(firstManual.addedCount()).isEqualTo(1);
		assertThat(firstManual.session().manualAddedCount()).isEqualTo(1);

		ProxySession pseudonymized = reviewUseCase.pseudonymize(session.id(), List.of(0, 1));
		String expectedPseudonymizedText = pseudonymized.pseudonymizedText();
		List<TextSpan> expectedActiveSpans = pseudonymized.activeSpans();
		Map<EntityType, Integer> expectedCounts = pseudonymized.entityCounts();
		AuditRecord auditBefore = auditRepo.findById(session.auditRecordId()).orElseThrow();

		ManualSpanUpdateResult duplicate = reviewUseCase.addManualSpans(
				session.id(),
				"Projekt Orion",
				EntityType.ORGANIZATION,
				false
		);
		assertThat(duplicate.addedCount()).isEqualTo(1);
		assertThat(duplicate.session().pseudonymizedText()).isEqualTo(expectedPseudonymizedText);
		assertThat(duplicate.session().activeSpans()).isEqualTo(expectedActiveSpans);
		assertThat(duplicate.session().entityCounts()).isEqualTo(expectedCounts);
		assertThat(duplicate.session().manualAddedCount()).isEqualTo(1);

		AuditRecord auditAfter = auditRepo.findById(session.auditRecordId()).orElseThrow();
		assertThat(auditAfter).isEqualTo(auditBefore);
	}

	@Test
	void skipsAuditUpdatesSafelyWhenAuditRecordIdIsNull() {
		UUID id = UUID.randomUUID();
		String text = "Mail: max@example.org";
		store.save(new ProxySession(
				id,
				text,
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DETERMINISTIC,
				false,
				List.of(new TextSpan(6, 21, EntityType.EMAIL, DetectionSource.DETERMINISTIC)),
				List.of(new TextSpan(6, 21, EntityType.EMAIL, DetectionSource.DETERMINISTIC)),
				null,
				Map.of(),
				Map.of(),
				FIXED_NOW,
				null,
				0
		));

		ManualSpanUpdateResult updated = reviewUseCase.addManualSpans(id, "Mail", EntityType.ORGANIZATION, false);
		assertThat(updated.addedCount()).isEqualTo(1);
		ProxySession pseudo = reviewUseCase.pseudonymize(id, List.of(0, 1));
		assertThat(pseudo.pseudonymizedText()).isEqualTo("[ORGANIZATION_1]: [EMAIL_1]");
		assertThat(auditRepo.countAll()).isZero();
	}

	@Test
	void throwsSessionNotFoundForMissingOrExpiredSession() {
		UUID missing = UUID.randomUUID();
		assertThatThrownBy(() -> reviewUseCase.addManualSpans(missing, "Test", EntityType.PERSON, true))
				.isInstanceOf(SessionNotFoundException.class);
		assertThatThrownBy(() -> reviewUseCase.pseudonymize(missing, List.of(0)))
				.isInstanceOf(SessionNotFoundException.class);
		assertThat(reviewUseCase.findSession(null)).isEmpty();
	}

	private static void assertAuditCountConsistency(AuditRecord record) {
		int sum = record.entityCounts().values().stream().mapToInt(Integer::intValue).sum();
		assertThat(record.detectedEntityCount()).isEqualTo(sum);
	}

	private static final class TestStore implements SessionStore {
		private final Map<UUID, ProxySession> data = new HashMap<>();

		@Override
		public Optional<ProxySession> findById(UUID id) {
			return Optional.ofNullable(data.get(id));
		}

		@Override
		public void save(ProxySession session) {
			data.put(session.id(), session);
		}

		@Override
		public void deleteById(UUID id) {
			data.remove(id);
		}

		@Override
		public int size() {
			return data.size();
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
}
