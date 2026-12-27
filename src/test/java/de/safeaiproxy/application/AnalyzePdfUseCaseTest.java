package de.safeaiproxy.application;

import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.detection.DeterministicDetectionPipeline;
import de.safeaiproxy.domain.engine.SpanMerger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalyzePdfUseCaseTest {

	private static final Instant FIXED_NOW = Instant.parse("2026-12-27T18:00:00Z");

	private InMemoryAuditRepo auditRepo;
	private AnalyzeTextUseCase analyzeTextUseCase;

	@BeforeEach
	void setUp() {
		auditRepo = new InMemoryAuditRepo();
		analyzeTextUseCase = new AnalyzeTextUseCase(
				DeterministicDetectionPipeline.withDefaultDetectors(),
				(text, profile) -> LlmDetectionResult.disabled(),
				new InMemorySessionStoreStub(),
				new SpanMerger(),
				auditRepo,
				Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
		);
	}

	@Test
	void analyzesPdfWithPdfAuditSourceTypeWithoutTruncation() {
		AnalyzePdfUseCase useCase = new AnalyzePdfUseCase(
				bytes -> "Kontakt: max@example.org",
				analyzeTextUseCase
		);

		AnalyzePdfResult result = useCase.analyzePdf(null, new byte[]{1, 2, 3}, PolicyProfile.GDPR_STANDARD);

		assertThat(result.textTruncated()).isFalse();
		assertThat(result.session().detectedSpans()).hasSize(1);
		assertThat(result.toString()).doesNotContain("max@example.org");

		AuditRecord record = auditRepo.findById(result.session().auditRecordId()).orElseThrow();
		assertThat(record.sourceType()).isEqualTo(AuditSourceType.PDF);
		assertThat(record.inputCharCount()).isEqualTo("Kontakt: max@example.org".length());
	}

	@Test
	void rejectsNullEmptyOversizedAndBlankExtractedText() {
		AnalyzePdfUseCase emptyExtractor = new AnalyzePdfUseCase(bytes -> "   ", analyzeTextUseCase);

		assertThatThrownBy(() -> emptyExtractor.analyzePdf(null, null, PolicyProfile.GDPR_STANDARD))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(PdfExtractionException.Reason.EMPTY_FILE);

		assertThatThrownBy(() -> emptyExtractor.analyzePdf(null, new byte[0], PolicyProfile.GDPR_STANDARD))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(PdfExtractionException.Reason.EMPTY_FILE);

		byte[] tooLarge = new byte[AnalyzePdfUseCase.MAX_FILE_SIZE_BYTES + 1];
		assertThatThrownBy(() -> emptyExtractor.analyzePdf(null, tooLarge, PolicyProfile.GDPR_STANDARD))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(PdfExtractionException.Reason.FILE_TOO_LARGE);

		assertThatThrownBy(() -> emptyExtractor.analyzePdf(null, new byte[]{1}, PolicyProfile.GDPR_STANDARD))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(PdfExtractionException.Reason.NO_EXTRACTABLE_TEXT);
	}

	@Test
	void truncatesLongTextAtMaxLengthAndRecordsTruncatedAuditCharCount() {
		String longText = "a".repeat(AnalyzePdfUseCase.MAX_TEXT_LENGTH + 250);
		AnalyzePdfUseCase useCase = new AnalyzePdfUseCase(bytes -> longText, analyzeTextUseCase);

		AnalyzePdfResult result = useCase.analyzePdf(null, new byte[]{1}, PolicyProfile.GDPR_STANDARD);

		assertThat(result.textTruncated()).isTrue();
		assertThat(result.session().originalText()).hasSize(AnalyzePdfUseCase.MAX_TEXT_LENGTH);
		AuditRecord record = auditRepo.findById(result.session().auditRecordId()).orElseThrow();
		assertThat(record.sourceType()).isEqualTo(AuditSourceType.PDF);
		assertThat(record.inputCharCount()).isEqualTo(AnalyzePdfUseCase.MAX_TEXT_LENGTH);
	}

	@Test
	void avoidsSplittingUtf16SurrogatePairAtTruncationBoundary() {
		String emoji = "\uD83D\uDE00";
		String longText = "a".repeat(AnalyzePdfUseCase.MAX_TEXT_LENGTH - 1) + emoji + "tail";
		AnalyzePdfUseCase useCase = new AnalyzePdfUseCase(bytes -> longText, analyzeTextUseCase);

		AnalyzePdfResult result = useCase.analyzePdf(null, new byte[]{1}, PolicyProfile.GDPR_STANDARD);

		assertThat(result.textTruncated()).isTrue();
		assertThat(result.session().originalText()).hasSize(AnalyzePdfUseCase.MAX_TEXT_LENGTH - 1);
		assertThat(Character.isHighSurrogate(
				result.session().originalText().charAt(result.session().originalText().length() - 1)
		)).isFalse();
	}

	@Test
	void rejectsExtractedTextThatBecomesBlankAfterTruncation() {
		String leadingSpaces = " ".repeat(AnalyzePdfUseCase.MAX_TEXT_LENGTH) + "Text erst nach dem Limit";
		AnalyzePdfUseCase useCase = new AnalyzePdfUseCase(bytes -> leadingSpaces, analyzeTextUseCase);

		assertThatThrownBy(() -> useCase.analyzePdf(null, new byte[]{1}, PolicyProfile.GDPR_STANDARD))
				.isInstanceOf(PdfExtractionException.class)
				.extracting("reason")
				.isEqualTo(PdfExtractionException.Reason.NO_EXTRACTABLE_TEXT);
		assertThat(auditRepo.countAll()).isZero();
	}

	private static final class InMemorySessionStoreStub implements SessionStore {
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
}
