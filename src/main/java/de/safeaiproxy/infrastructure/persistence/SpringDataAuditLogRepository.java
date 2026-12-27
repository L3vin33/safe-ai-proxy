package de.safeaiproxy.infrastructure.persistence;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Spring Data JDBC repository for the {@link AuditLogEntity} aggregate.
 */
interface SpringDataAuditLogRepository extends CrudRepository<AuditLogEntity, Long> {

	@Query("""
			SELECT * FROM audit_log
			WHERE (:policyProfile IS NULL OR policy_profile = :policyProfile)
			  AND (:detectionMode IS NULL OR detection_mode = :detectionMode)
			ORDER BY created_at DESC, id DESC
			""")
	List<AuditLogEntity> findFiltered(
			@Param("policyProfile") String policyProfile,
			@Param("detectionMode") String detectionMode
	);
}
