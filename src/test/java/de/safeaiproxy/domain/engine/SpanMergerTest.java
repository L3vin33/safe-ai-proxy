package de.safeaiproxy.domain.engine;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpanMergerTest {

	private final SpanMerger merger = new SpanMerger();

	@Test
	void returnsEmptyListWhenCandidatesEmpty() {
		assertThat(merger.merge(List.of(), 0)).isEmpty();
		assertThat(merger.merge(List.of(), 20)).isEmpty();
	}

	@Test
	void prioritizesManualOverDeterministicOverLlm() {
		TextSpan llm = new TextSpan(0, 10, EntityType.PERSON, DetectionSource.LLM);
		TextSpan det = new TextSpan(2, 8, EntityType.EMAIL, DetectionSource.DETERMINISTIC);
		TextSpan manual = new TextSpan(4, 6, EntityType.SECRET, DetectionSource.MANUAL);

		assertThat(merger.merge(List.of(llm, det), 20)).containsExactly(det);
		assertThat(merger.merge(List.of(llm, det, manual), 20)).containsExactly(manual);
	}

	@Test
	void breaksSourceTiesByLongerSpanThenEarlierStartThenEntityTypeOrdinal() {
		TextSpan shorter = new TextSpan(2, 6, EntityType.PERSON, DetectionSource.DETERMINISTIC);
		TextSpan longer = new TextSpan(1, 8, EntityType.IBAN, DetectionSource.DETERMINISTIC);
		assertThat(merger.merge(List.of(shorter, longer), 20)).containsExactly(longer);

		TextSpan earlier = new TextSpan(0, 5, EntityType.LOCATION, DetectionSource.LLM);
		TextSpan later = new TextSpan(3, 8, EntityType.PERSON, DetectionSource.LLM);
		assertThat(merger.merge(List.of(later, earlier), 20)).containsExactly(earlier);

		TextSpan lowerOrdinal = new TextSpan(2, 7, EntityType.PERSON, DetectionSource.MANUAL);
		TextSpan higherOrdinal = new TextSpan(2, 7, EntityType.SECRET, DetectionSource.MANUAL);
		assertThat(merger.merge(List.of(higherOrdinal, lowerOrdinal), 20)).containsExactly(lowerOrdinal);
	}

	@Test
	void keepsNonOverlappingAndAdjacentSpansSortedAscendingByStart() {
		TextSpan third = new TextSpan(10, 15, EntityType.PHONE, DetectionSource.DETERMINISTIC);
		TextSpan first = new TextSpan(0, 5, EntityType.PERSON, DetectionSource.MANUAL);
		TextSpan second = new TextSpan(5, 10, EntityType.LOCATION, DetectionSource.LLM);
		TextSpan conflict = new TextSpan(2, 7, EntityType.EMAIL, DetectionSource.LLM);

		List<TextSpan> merged = merger.merge(List.of(third, conflict, second, first), 20);

		assertThat(merged).containsExactly(first, second, third);
		assertThatThrownBy(() -> merged.add(conflict))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsNullInputsNegativeTextLengthAndOutOfBoundsSpans() {
		TextSpan valid = new TextSpan(0, 5, EntityType.EMAIL, DetectionSource.DETERMINISTIC);

		assertThatThrownBy(() -> merger.merge(null, 10))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> merger.merge(Arrays.asList(valid, null), 10))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> merger.merge(List.of(), -1))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> merger.merge(List.of(valid), 4))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
