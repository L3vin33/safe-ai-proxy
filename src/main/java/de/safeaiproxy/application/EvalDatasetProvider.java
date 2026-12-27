package de.safeaiproxy.application;

import java.util.List;

/**
 * Port loading the synthetic, PII-free evaluation dataset used to compare Java-only vs. Hybrid detection.
 */
public interface EvalDatasetProvider {

	/**
	 * Loads all evaluation cases in deterministic order.
	 *
	 * @return immutable list of {@link EvalDatasetCase} instances
	 */
	List<EvalDatasetCase> loadCases();
}
