package de.safeaiproxy.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Form DTO for submitting text to be analyzed by the detection pipeline.
 */
public class AnalyzeTextForm {

	public static final int MAX_TEXT_LENGTH = 50_000;

	@NotBlank(message = "Bitte geben Sie einen Text zur Analyse ein.")
	@Size(max = MAX_TEXT_LENGTH, message = "Der Eingabetext darf maximal 50.000 Zeichen lang sein.")
	private String text = "";

	public String getText() {
		return text;
	}

	public void setText(String text) {
		this.text = text;
	}
}
