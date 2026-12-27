package de.safeaiproxy.application;

/**
 * Mode describing which detection stages ran for a session analysis.
 */
public enum DetectionMode {
	HYBRID("Hybrid (Regeln + Ollama)"),
	DETERMINISTIC("Deterministisch (nur Regeln)"),
	DEMO("Demo-Modus (Regeln + Mock-LLM)");

	private final String displayNameDe;

	DetectionMode(String displayNameDe) {
		this.displayNameDe = displayNameDe;
	}

	/**
	 * Returns the German display label for the UI.
	 *
	 * @return German detection mode label
	 */
	public String displayNameDe() {
		return displayNameDe;
	}
}
