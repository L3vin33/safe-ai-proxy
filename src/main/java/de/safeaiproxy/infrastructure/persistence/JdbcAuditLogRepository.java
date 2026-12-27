package de.safeaiproxy.infrastructure.persistence;

import de.safeaiproxy.application.AuditFilter;
import de.safeaiproxy.application.AuditLogRepository;
import de.safeaiproxy.application.AuditRecord;
import de.safeaiproxy.application.AuditSourceType;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Spring Data JDBC adapter implementing {@link AuditLogRepository}.
 * Uses batch loading for child entity counts in {@link #findAll(AuditFilter)} to guarantee
 * complete hydration without N+1 queries.
 */
@Repository
public class JdbcAuditLogRepository implements AuditLogRepository {

	private final SpringDataAuditLogRepository springDataRepository;
	private final JdbcTemplate jdbcTemplate;

	public JdbcAuditLogRepository(SpringDataAuditLogRepository springDataRepository, JdbcTemplate jdbcTemplate) {
		this.springDataRepository = Objects.requireNonNull(springDataRepository, "springDataRepository must not be null");
		this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
	}

	@Override
	@Transactional
	public AuditRecord save(AuditRecord record) {
		Objects.requireNonNull(record, "record must not be null");
		AuditLogEntity entity = toEntity(record);
		AuditLogEntity saved = springDataRepository.save(entity);
		return toDomain(saved, toEntityCountMap(saved.getEntityCounts()));
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<AuditRecord> findById(long id) {
		return springDataRepository.findById(id)
				.map(entity -> toDomain(entity, toEntityCountMap(entity.getEntityCounts())));
	}

	@Override
	@Transactional(readOnly = true)
	public List<AuditRecord> findAll(AuditFilter filter) {
		AuditFilter effective = filter == null ? AuditFilter.all() : filter;
		String policy = effective.policyProfile() == null ? null : effective.policyProfile().name();
		String mode = effective.detectionMode() == null ? null : effective.detectionMode().name();

		List<AuditLogEntity> entities = springDataRepository.findFiltered(policy, mode);
		if (entities.isEmpty()) {
			return List.of();
		}

		Map<Long, Map<EntityType, Integer>> countsByLogId = loadEntityCountsBatch(entities);
		List<AuditRecord> results = new ArrayList<>(entities.size());
		for (AuditLogEntity entity : entities) {
			results.add(toDomain(entity, countsByLogId.getOrDefault(entity.getId(), Map.of())));
		}
		return results;
	}

	@Override
	@Transactional(readOnly = true)
	public long countAll() {
		return springDataRepository.count();
	}

	private Map<Long, Map<EntityType, Integer>> loadEntityCountsBatch(List<AuditLogEntity> entities) {
		List<Long> ids = entities.stream()
				.map(AuditLogEntity::getId)
				.filter(Objects::nonNull)
				.toList();
		if (ids.isEmpty()) {
			return Map.of();
		}

		String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
		String sql = "SELECT audit_log_id, entity_type, entity_count "
				+ "FROM audit_log_entity_counts WHERE audit_log_id IN (" + placeholders + ")";

		Map<Long, EnumMap<EntityType, Integer>> grouped = new HashMap<>();
		jdbcTemplate.query(sql, rs -> {
			long logId = rs.getLong("audit_log_id");
			EntityType entityType = EntityType.valueOf(rs.getString("entity_type"));
			int count = rs.getInt("entity_count");
			grouped.computeIfAbsent(logId, ignored -> new EnumMap<>(EntityType.class))
					.put(entityType, count);
		}, ids.toArray());

		Map<Long, Map<EntityType, Integer>> result = new HashMap<>(grouped.size());
		grouped.forEach((logId, map) -> result.put(logId, Collections.unmodifiableMap(map)));
		return result;
	}

	private static AuditLogEntity toEntity(AuditRecord record) {
		Set<AuditLogEntityCountRow> rows = new HashSet<>(record.entityCounts().size());
		for (Map.Entry<EntityType, Integer> entry : record.entityCounts().entrySet()) {
			rows.add(new AuditLogEntityCountRow(entry.getKey().name(), entry.getValue()));
		}
		return new AuditLogEntity(
				record.id(),
				record.createdAt().atOffset(ZoneOffset.UTC),
				record.policyProfile().name(),
				record.detectionMode().name(),
				record.sourceType().name(),
				record.inputCharCount(),
				record.detectedEntityCount(),
				record.manualEditsCount(),
				record.durationMs(),
				rows
		);
	}

	private static Map<EntityType, Integer> toEntityCountMap(Set<AuditLogEntityCountRow> rows) {
		if (rows == null || rows.isEmpty()) {
			return Map.of();
		}
		EnumMap<EntityType, Integer> counts = new EnumMap<>(EntityType.class);
		for (AuditLogEntityCountRow row : rows) {
			counts.put(EntityType.valueOf(row.getEntityType()), row.getEntityCount());
		}
		return Collections.unmodifiableMap(counts);
	}

	private static AuditRecord toDomain(AuditLogEntity entity, Map<EntityType, Integer> counts) {
		return new AuditRecord(
				entity.getId(),
				entity.getCreatedAt().toInstant(),
				PolicyProfile.valueOf(entity.getPolicyProfile()),
				DetectionMode.valueOf(entity.getDetectionMode()),
				AuditSourceType.valueOf(entity.getSourceType()),
				entity.getInputCharCount(),
				entity.getDetectedEntityCount(),
				entity.getManualEditsCount(),
				entity.getDurationMs(),
				counts
		);
	}
}
