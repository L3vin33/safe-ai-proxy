package de.safeaiproxy.application;

import java.util.List;
import java.util.Optional;

/**
 * Port for persisting and querying zero-plaintext {@link AuditRecord} metadata.
 */
public interface AuditLogRepository {

	/**
	 * Inserts a new record (when {@code id == null}) or updates an existing record.
	 *
	 * @param record metadata record to persist
	 * @return persisted record including generated identifier
	 */
	AuditRecord save(AuditRecord record);

	/**
	 * Looks up a single audit record by identifier.
	 *
	 * @param id database identifier
	 * @return matching record if present
	 */
	Optional<AuditRecord> findById(long id);

	/**
	 * Returns all records matching {@code filter}, ordered newest first ({@code created_at DESC, id DESC}).
	 *
	 * @param filter filter criteria (nullable treated as {@link AuditFilter#all()})
	 * @return matching records ordered newest first
	 */
	List<AuditRecord> findAll(AuditFilter filter);

	/**
	 * Returns the total number of persisted audit entries.
	 *
	 * @return total entry count
	 */
	long countAll();
}
