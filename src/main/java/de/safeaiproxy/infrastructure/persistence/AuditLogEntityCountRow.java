package de.safeaiproxy.infrastructure.persistence;

import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.util.Objects;

/**
 * Spring Data JDBC value object representing one row in {@code audit_log_entity_counts}.
 */
@Table("AUDIT_LOG_ENTITY_COUNTS")
public class AuditLogEntityCountRow {

	@Column("ENTITY_TYPE")
	private String entityType;

	@Column("ENTITY_COUNT")
	private int entityCount;

	public AuditLogEntityCountRow() {
	}

	public AuditLogEntityCountRow(String entityType, int entityCount) {
		this.entityType = Objects.requireNonNull(entityType, "entityType must not be null");
		this.entityCount = entityCount;
	}

	public String getEntityType() {
		return entityType;
	}

	public void setEntityType(String entityType) {
		this.entityType = entityType;
	}

	public int getEntityCount() {
		return entityCount;
	}

	public void setEntityCount(int entityCount) {
		this.entityCount = entityCount;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof AuditLogEntityCountRow that)) {
			return false;
		}
		return entityCount == that.entityCount && Objects.equals(entityType, that.entityType);
	}

	@Override
	public int hashCode() {
		return Objects.hash(entityType, entityCount);
	}
}
