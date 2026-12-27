package de.safeaiproxy.infrastructure.persistence;

import de.safeaiproxy.application.AuditFilter;
import de.safeaiproxy.application.AuditLogRepository;
import de.safeaiproxy.application.AuditRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("demo")
@TestPropertySource(properties = "safeaiproxy.audit.demo-seed=true")
class DemoAuditDataSeederTest {

	@Autowired
	private DemoAuditDataSeeder seeder;

	@Autowired
	private AuditLogRepository repository;

	@Test
	void seedsSixConsistentSyntheticEntriesIdempotentlyWhenEnabled() {
		List<AuditRecord> entries = repository.findAll(AuditFilter.all());
		assertThat(entries).hasSize(6);

		for (AuditRecord record : entries) {
			int sum = record.entityCounts().values().stream().mapToInt(Integer::intValue).sum();
			assertThat(record.detectedEntityCount()).isEqualTo(sum);
			assertThat(record.entityCounts()).isNotEmpty();
		}

		// Calling seeder again must not duplicate entries
		seeder.run(null);
		assertThat(repository.countAll()).isEqualTo(6L);
	}
}
