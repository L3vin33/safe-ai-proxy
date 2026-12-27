package de.safeaiproxy.web.dto;

import de.safeaiproxy.domain.EntityType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Form DTO for manually adding a {@code MANUAL} entity span during human-in-the-loop review.
 */
public class ManualSpanForm {

	public static final int MAX_TERM_LENGTH = 500;

	@NotBlank(message = "Bitte geben Sie einen Begriff zum Markieren ein.")
	@Size(max = MAX_TERM_LENGTH, message = "Der Begriff darf maximal 500 Zeichen lang sein.")
	private String term = "";

	@NotNull(message = "Bitte wählen Sie einen Entitätstyp aus.")
	private EntityType entityType = EntityType.PERSON;

	private boolean matchAllOccurrences = true;

	public String getTerm() {
		return term;
	}

	public void setTerm(String term) {
		this.term = term;
	}

	public EntityType getEntityType() {
		return entityType;
	}

	public void setEntityType(EntityType entityType) {
		this.entityType = entityType;
	}

	public boolean isMatchAllOccurrences() {
		return matchAllOccurrences;
	}

	public void setMatchAllOccurrences(boolean matchAllOccurrences) {
		this.matchAllOccurrences = matchAllOccurrences;
	}
}
