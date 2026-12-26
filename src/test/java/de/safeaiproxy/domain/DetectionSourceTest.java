package de.safeaiproxy.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DetectionSourceTest {

	@Test
	void definesPriorityOrderManualGreaterThanDeterministicGreaterThanLlm() {
		assertThat(DetectionSource.MANUAL.priority())
				.isGreaterThan(DetectionSource.DETERMINISTIC.priority());
		assertThat(DetectionSource.DETERMINISTIC.priority())
				.isGreaterThan(DetectionSource.LLM.priority());
	}
}
