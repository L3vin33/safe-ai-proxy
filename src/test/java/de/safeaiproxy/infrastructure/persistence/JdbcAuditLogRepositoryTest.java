package de.safeaiproxy.infrastructure.persistence;

import de.safeaiproxy.application.AuditFilter;
import de.safeaiproxy.application.AuditLogRepository;
import de.safeaiproxy.application.AuditRecord;
import de.safeaiproxy.application.AuditSourceType;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class JdbcAuditLogRepositoryTest {

	@Autowired
	private AuditLogRepository repository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void cleanAuditLog() {
		jdbcTemplate.update("DELETE FROM audit_log");
	}

	@Test
	void savesUpdatesReplacesChildCountsAtomicallyAndFiltersWithFullHydration() {
		Instant t1 = Instant.parse("2026-12-27T10:00:00Z");
		Instant t2 = Instant.parse("2026-12-27T11:00:00Z");

		AuditRecord inserted1 = repository.save(new AuditRecord(
				null,
				t1,
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DETERMINISTIC,
				AuditSourceType.TEXT,
				500,
				3,
				0,
				15L,
				Map.of(EntityType.PERSON, 2, EntityType.EMAIL, 1)
		));
		AuditRecord inserted2 = repository.save(new AuditRecord(
				null,
				t2,
				PolicyProfile.DEV_LOGS,
				DetectionMode.DEMO,
				AuditSourceType.PDF,
				1200,
				2,
				1,
				40L,
				Map.of(EntityType.SECRET, 1, EntityType.IP_ADDRESS, 1)
		));

		assertThat(inserted1.id()).isNotNull();
		assertThat(inserted2.id()).isNotNull();
		assertThat(repository.countAll()).isEqualTo(2L);

		// Atomic update replacing child entity counts
		AuditRecord updated = repository.save(inserted1.withUpdatedReview(
				2,
				2,
				Map.of(EntityType.IBAN, 1, EntityType.SECRET, 1)
		));
		assertThat(updated.id()).isEqualTo(inserted1.id());

		AuditRecord reloaded = repository.findById(inserted1.id()).orElseThrow();
		assertThat(reloaded.detectedEntityCount()).isEqualTo(2);
		assertThat(reloaded.manualEditsCount()).isEqualTo(2);
		assertThat(reloaded.entityCounts()).containsOnly(
				Map.entry(EntityType.IBAN, 1),
				Map.entry(EntityType.SECRET, 1)
		);

		// Verify newest-first ordering AND complete child count hydration on findAll
		List<AuditRecord> all = repository.findAll(AuditFilter.all());
		assertThat(all).hasSize(2);
		assertThat(all.get(0).id()).isEqualTo(inserted2.id());
		assertThat(all.get(0).entityCounts()).containsOnly(
				Map.entry(EntityType.SECRET, 1),
				Map.entry(EntityType.IP_ADDRESS, 1)
		);
		assertThat(all.get(1).id()).isEqualTo(inserted1.id());
		assertThat(all.get(1).entityCounts()).containsOnly(
				Map.entry(EntityType.IBAN, 1),
				Map.entry(EntityType.SECRET, 1)
		);

		// Filter checks
		assertThat(repository.findAll(new AuditFilter(PolicyProfile.DEV_LOGS, null)))
				.extracting(AuditRecord::id)
				.containsExactly(inserted2.id());
		assertThat(repository.findAll(new AuditFilter(null, DetectionMode.DETERMINISTIC)))
				.extracting(AuditRecord::id)
				.containsExactly(inserted1.id());
		assertThat(repository.findAll(new AuditFilter(PolicyProfile.DEV_LOGS, DetectionMode.DETERMINISTIC)))
				.isEmpty();
	}
}
