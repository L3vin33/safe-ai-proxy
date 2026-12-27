package de.safeaiproxy.infrastructure.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Spring Data JDBC aggregate root mapped to {@code audit_log} and its child table
 * {@code audit_log_entity_counts}. Stores strictly zero-plaintext metadata.
 */
@Table("AUDIT_LOG")
public class AuditLogEntity {

	@Id
	private Long id;

	@Column("CREATED_AT")
	private OffsetDateTime createdAt;

	@Column("POLICY_PROFILE")
	private String policyProfile;

	@Column("DETECTION_MODE")
	private String detectionMode;

	@Column("SOURCE_TYPE")
	private String sourceType;

	@Column("INPUT_CHAR_COUNT")
	private int inputCharCount;

	@Column("DETECTED_ENTITY_COUNT")
	private int detectedEntityCount;

	@Column("MANUAL_EDITS_COUNT")
	private int manualEditsCount;

	@Column("DURATION_MS")
	private long durationMs;

	@MappedCollection(idColumn = "AUDIT_LOG_ID")
	private Set<AuditLogEntityCountRow> entityCounts = new HashSet<>();

	public AuditLogEntity() {
	}

	public AuditLogEntity(
			Long id,
			OffsetDateTime createdAt,
			String policyProfile,
			String detectionMode,
			String sourceType,
			int inputCharCount,
			int detectedEntityCount,
			int manualEditsCount,
			long durationMs,
			Set<AuditLogEntityCountRow> entityCounts
	) {
		this.id = id;
		this.createdAt = createdAt;
		this.policyProfile = policyProfile;
		this.detectionMode = detectionMode;
		this.sourceType = sourceType;
		this.inputCharCount = inputCharCount;
		this.detectedEntityCount = detectedEntityCount;
		this.manualEditsCount = manualEditsCount;
		this.durationMs = durationMs;
		this.entityCounts = entityCounts == null ? new HashSet<>() : new HashSet<>(entityCounts);
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public String getPolicyProfile() {
		return policyProfile;
	}

	public void setPolicyProfile(String policyProfile) {
		this.policyProfile = policyProfile;
	}

	public String getDetectionMode() {
		return detectionMode;
	}

	public void setDetectionMode(String detectionMode) {
		this.detectionMode = detectionMode;
	}

	public String getSourceType() {
		return sourceType;
	}

	public void setSourceType(String sourceType) {
		this.sourceType = sourceType;
	}

	public int getInputCharCount() {
		return inputCharCount;
	}

	public void setInputCharCount(int inputCharCount) {
		this.inputCharCount = inputCharCount;
	}

	public int getDetectedEntityCount() {
		return detectedEntityCount;
	}

	public void setDetectedEntityCount(int detectedEntityCount) {
		this.detectedEntityCount = detectedEntityCount;
	}

	public int getManualEditsCount() {
		return manualEditsCount;
	}

	public void setManualEditsCount(int manualEditsCount) {
		this.manualEditsCount = manualEditsCount;
	}

	public long getDurationMs() {
		return durationMs;
	}

	public void setDurationMs(long durationMs) {
		this.durationMs = durationMs;
	}

	public Set<AuditLogEntityCountRow> getEntityCounts() {
		return entityCounts;
	}

	public void setEntityCounts(Set<AuditLogEntityCountRow> entityCounts) {
		this.entityCounts = entityCounts == null ? new HashSet<>() : new HashSet<>(entityCounts);
	}
}
