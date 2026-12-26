package de.safeaiproxy.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextSpanTest {

	@Test
	void computesLengthAndExtractsSubstring() {
		String text = "Kontakt: max.muster@example.org";
		TextSpan span = new TextSpan(9, 31, EntityType.EMAIL, DetectionSource.DETERMINISTIC);

		assertThat(span.length()).isEqualTo(22);
		assertThat(span.extractFrom(text)).isEqualTo("max.muster@example.org");
	}

	@Test
	void detectsOverlapsAndTreatsAdjacentSpansAsDisjoint() {
		TextSpan first = new TextSpan(0, 5, EntityType.PERSON, DetectionSource.MANUAL);
		TextSpan adjacent = new TextSpan(5, 10, EntityType.LOCATION, DetectionSource.MANUAL);
		TextSpan overlapping = new TextSpan(4, 8, EntityType.ORGANIZATION, DetectionSource.LLM);
		TextSpan contained = new TextSpan(1, 4, EntityType.PERSON, DetectionSource.DETERMINISTIC);

		assertThat(first.overlaps(adjacent)).isFalse();
		assertThat(adjacent.overlaps(first)).isFalse();
		assertThat(first.overlaps(overlapping)).isTrue();
		assertThat(overlapping.overlaps(first)).isTrue();
		assertThat(first.overlaps(contained)).isTrue();
		assertThat(contained.overlaps(first)).isTrue();
	}

	@Test
	void rejectsInvalidBoundsAndNullArguments() {
		assertThatThrownBy(() -> new TextSpan(-1, 3, EntityType.PERSON, DetectionSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new TextSpan(3, 3, EntityType.PERSON, DetectionSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new TextSpan(5, 3, EntityType.PERSON, DetectionSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new TextSpan(0, 2, null, DetectionSource.MANUAL))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new TextSpan(0, 2, EntityType.PERSON, null))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	void rejectsNullAndOutOfBoundsExtraction() {
		TextSpan span = new TextSpan(2, 6, EntityType.SECRET, DetectionSource.DETERMINISTIC);

		assertThatThrownBy(() -> span.overlaps(null))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> span.extractFrom(null))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> span.extractFrom("12345"))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
