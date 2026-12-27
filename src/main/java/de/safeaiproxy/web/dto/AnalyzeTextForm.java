package de.safeaiproxy.web.dto;

import de.safeaiproxy.domain.PolicyProfile;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Form DTO for submitting text and policy selection to be analyzed by the detection pipeline.
 */
public class AnalyzeTextForm {

	public static final int MAX_TEXT_LENGTH = 50_000;

	@NotBlank(message = "Bitte geben Sie einen Text zur Analyse ein.")
	@Size(max = MAX_TEXT_LENGTH, message = "Der Eingabetext darf maximal 50.000 Zeichen lang sein.")
	private String text = "";

	private PolicyProfile policyProfile = PolicyProfile.GDPR_STANDARD;

	public String getText() {
		return text;
	}

	public void setText(String text) {
		this.text = text;
	}

	public PolicyProfile getPolicyProfile() {
		return policyProfile != null ? policyProfile : PolicyProfile.GDPR_STANDARD;
	}

	public void setPolicyProfile(PolicyProfile policyProfile) {
		this.policyProfile = policyProfile != null ? policyProfile : PolicyProfile.GDPR_STANDARD;
	}
}
