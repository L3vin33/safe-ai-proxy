package de.safeaiproxy.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Form DTO for submitting a cloud AI response to be re-hydrated locally in RAM.
 */
public class RehydrateForm {

	public static final int MAX_RESPONSE_LENGTH = 50_000;

	@NotBlank(message = "Bitte fügen Sie die Antwort der Cloud-KI ein.")
	@Size(max = MAX_RESPONSE_LENGTH, message = "Die KI-Antwort darf maximal 50.000 Zeichen lang sein.")
	private String aiResponse = "";

	public String getAiResponse() {
		return aiResponse;
	}

	public void setAiResponse(String aiResponse) {
		this.aiResponse = aiResponse;
	}
}
