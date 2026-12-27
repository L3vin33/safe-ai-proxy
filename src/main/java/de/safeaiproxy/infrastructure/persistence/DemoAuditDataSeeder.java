package de.safeaiproxy.infrastructure.persistence;

import de.safeaiproxy.application.AuditLogRepository;
import de.safeaiproxy.application.AuditRecord;
import de.safeaiproxy.application.AuditSourceType;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Seeds idempotent, strictly synthetic zero-plaintext audit metadata in the {@code demo} profile
 * when {@code safeaiproxy.audit.demo-seed=true} and the audit log is empty.
 */
@Component
@Profile("demo")
@ConditionalOnProperty(name = "safeaiproxy.audit.demo-seed", havingValue = "true")
public class DemoAuditDataSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoAuditDataSeeder.class);

	private final AuditLogRepository auditLogRepository;
	private final Clock clock;

	public DemoAuditDataSeeder(AuditLogRepository auditLogRepository, Clock clock) {
		this.auditLogRepository = Objects.requireNonNull(auditLogRepository, "auditLogRepository must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	@Override
	public void run(ApplicationArguments args) {
		if (auditLogRepository.countAll() > 0) {
			return;
		}
		Instant now = clock.instant();
		List<AuditRecord> samples = List.of(
				new AuditRecord(
						null,
						now.minus(Duration.ofHours(6)),
						PolicyProfile.GDPR_STANDARD,
						DetectionMode.DEMO,
						AuditSourceType.TEXT,
						1240,
						5,
						1,
						42L,
						Map.of(EntityType.PERSON, 2, EntityType.ORGANIZATION, 1, EntityType.EMAIL, 1, EntityType.LOCATION, 1)
				),
				new AuditRecord(
						null,
						now.minus(Duration.ofHours(4)),
						PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE,
						DetectionMode.DEMO,
						AuditSourceType.TEXT,
						980,
						4,
						0,
						58L,
						Map.of(EntityType.PERSON, 1, EntityType.INSURANCE_ID, 1, EntityType.PHONE, 1, EntityType.EMAIL, 1)
				),
				new AuditRecord(
						null,
						now.minus(Duration.ofHours(3)),
						PolicyProfile.DEV_LOGS,
						DetectionMode.DETERMINISTIC,
						AuditSourceType.TEXT,
						2150,
						6,
						2,
						19L,
						Map.of(EntityType.SECRET, 2, EntityType.IP_ADDRESS, 3, EntityType.EMAIL, 1)
				),
				new AuditRecord(
						null,
						now.minus(Duration.ofHours(2)),
						PolicyProfile.GDPR_STANDARD,
						DetectionMode.DETERMINISTIC,
						AuditSourceType.TEXT,
						640,
						3,
						0,
						14L,
						Map.of(EntityType.IBAN, 1, EntityType.EMAIL, 1, EntityType.PHONE, 1)
				),
				new AuditRecord(
						null,
						now.minus(Duration.ofMinutes(45)),
						PolicyProfile.HEALTHCARE_CUSTOMER_SERVICE,
						DetectionMode.DEMO,
						AuditSourceType.TEXT,
						1520,
						5,
						1,
						63L,
						Map.of(EntityType.PERSON, 2, EntityType.INSURANCE_ID, 1, EntityType.IBAN, 1, EntityType.LOCATION, 1)
				),
				new AuditRecord(
						null,
						now.minus(Duration.ofMinutes(15)),
						PolicyProfile.DEV_LOGS,
						DetectionMode.DEMO,
						AuditSourceType.TEXT,
						1890,
						4,
						1,
						31L,
						Map.of(EntityType.SECRET, 2, EntityType.IP_ADDRESS, 1, EntityType.PERSON, 1)
				)
		);
		for (AuditRecord sample : samples) {
			auditLogRepository.save(sample);
		}
		log.info("Seeded {} synthetic zero-plaintext audit log entries for demo profile", samples.size());
	}
}
