package de.safeaiproxy.domain.evaluation;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class EvaluationCalculatorTest {

	private final EvaluationCalculator calculator = new EvaluationCalculator();

	@Test
	void returnsZeroMetricsWithoutNanWhenBothListsEmpty() {
		EvaluationReport report = calculator.evaluate(List.of(), List.of());

		assertZeroMetrics(report.strictExactMatch());
		assertZeroMetrics(report.overlapMatch());
	}

	@Test
	void ignoresDetectionSourceForStrictExactMatchAndAveragesMacroOverActiveTypesOnly() {
		List<TextSpan> gt = List.of(
				new TextSpan(0, 5, EntityType.PERSON, DetectionSource.MANUAL),
				new TextSpan(10, 20, EntityType.EMAIL, DetectionSource.MANUAL)
		);
		List<TextSpan> pred = List.of(
				new TextSpan(0, 5, EntityType.PERSON, DetectionSource.LLM),
				new TextSpan(12, 22, EntityType.EMAIL, DetectionSource.DETERMINISTIC)
		);

		EvaluationReport report = calculator.evaluate(gt, pred);

		EvaluationMetrics strict = report.strictExactMatch();
		assertThat(strict.totalTruePositives()).isEqualTo(1);
		assertThat(strict.totalFalsePositives()).isEqualTo(1);
		assertThat(strict.totalFalseNegatives()).isEqualTo(1);
		assertThat(strict.microPrecision()).isCloseTo(0.5, within(1e-9));
		assertThat(strict.microRecall()).isCloseTo(0.5, within(1e-9));
		assertThat(strict.microF1()).isCloseTo(0.5, within(1e-9));
		// Active types: PERSON (F1=1.0), EMAIL (F1=0.0) -> macroF1 = 0.5
		assertThat(strict.macroF1()).isCloseTo(0.5, within(1e-9));
		assertThat(strict.perType()).hasSize(EntityType.values().length);
		assertThat(strict.perType().get(EntityType.IBAN).f1()).isEqualTo(0.0);

		EvaluationMetrics overlap = report.overlapMatch();
		assertThat(overlap.totalTruePositives()).isEqualTo(2);
		assertThat(overlap.totalFalsePositives()).isZero();
		assertThat(overlap.totalFalseNegatives()).isZero();
		assertThat(overlap.microF1()).isCloseTo(1.0, within(1e-9));
		assertThat(overlap.macroF1()).isCloseTo(1.0, within(1e-9));
	}

	@Test
	void enforcesStrictOneToOneOverlapMatchingWithDeterministicTieBreaking() {
		// One ground truth span overlapped by two predictions -> at most 1 TP and 1 FP.
		List<TextSpan> gt = List.of(new TextSpan(0, 10, EntityType.PERSON, DetectionSource.MANUAL));
		List<TextSpan> pred = List.of(
				new TextSpan(0, 4, EntityType.PERSON, DetectionSource.LLM),
				new TextSpan(2, 10, EntityType.PERSON, DetectionSource.LLM)
		);

		EvaluationMetrics overlap = calculator.evaluate(gt, pred).overlapMatch();

		assertThat(overlap.totalTruePositives()).isEqualTo(1);
		assertThat(overlap.totalFalsePositives()).isEqualTo(1);
		assertThat(overlap.totalFalseNegatives()).isZero();
		assertThat(overlap.microPrecision()).isCloseTo(0.5, within(1e-9));
		assertThat(overlap.microRecall()).isCloseTo(1.0, within(1e-9));
		assertThat(overlap.microF1()).isCloseTo(2.0 / 3.0, within(1e-9));
	}

	@Test
	void doesNotMatchDifferentEntityTypesEvenWhenBoundsAreIdentical() {
		List<TextSpan> gt = List.of(new TextSpan(0, 8, EntityType.LOCATION, DetectionSource.MANUAL));
		List<TextSpan> pred = List.of(new TextSpan(0, 8, EntityType.PERSON, DetectionSource.LLM));

		EvaluationReport report = calculator.evaluate(gt, pred);
		assertThat(report.strictExactMatch().totalTruePositives()).isZero();
		assertThat(report.overlapMatch().totalTruePositives()).isZero();
		assertThat(report.overlapMatch().totalFalsePositives()).isEqualTo(1);
		assertThat(report.overlapMatch().totalFalseNegatives()).isEqualTo(1);
	}

	@Test
	void prefersLargerOverlapThenHigherIouInGreedyOneToOneMatching() {
		// gt0=[0,10), gt1=[6,14); pred0=[0,4) overlaps gt0 by 4, pred1=[4,12) overlaps gt0 by 6 and gt1 by 6.
		// Larger overlap pairs (gt0,pred1)=6 and (gt1,pred1)=6 tie on overlapLen=6:
		// IoU(gt0,pred1) = 6/12 = 0.5, IoU(gt1,pred1) = 6/10 = 0.6 -> (gt1,pred1) wins, leaving (gt0,pred0)=4 -> TP=2!
		List<TextSpan> gt = List.of(
				new TextSpan(0, 10, EntityType.PERSON, DetectionSource.MANUAL),
				new TextSpan(6, 14, EntityType.PERSON, DetectionSource.MANUAL)
		);
		List<TextSpan> pred = List.of(
				new TextSpan(0, 4, EntityType.PERSON, DetectionSource.LLM),
				new TextSpan(4, 12, EntityType.PERSON, DetectionSource.LLM)
		);

		EvaluationMetrics overlap = calculator.evaluate(gt, pred).overlapMatch();
		assertThat(overlap.totalTruePositives()).isEqualTo(2);
		assertThat(overlap.totalFalsePositives()).isZero();
		assertThat(overlap.totalFalseNegatives()).isZero();
	}

	@Test
	void rejectsNullInputsAndNullElements() {
		TextSpan span = new TextSpan(0, 3, EntityType.EMAIL, DetectionSource.MANUAL);
		assertThatThrownBy(() -> calculator.evaluate(null, List.of()))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> calculator.evaluate(List.of(), null))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> calculator.evaluate(Arrays.asList(span, null), List.of()))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> calculator.evaluate(List.of(), Arrays.asList(span, null)))
				.isInstanceOf(NullPointerException.class);
	}

	private static void assertZeroMetrics(EvaluationMetrics metrics) {
		assertThat(metrics.totalTruePositives()).isZero();
		assertThat(metrics.totalFalsePositives()).isZero();
		assertThat(metrics.totalFalseNegatives()).isZero();
		assertThat(metrics.microPrecision()).isEqualTo(0.0);
		assertThat(metrics.microRecall()).isEqualTo(0.0);
		assertThat(metrics.microF1()).isEqualTo(0.0);
		assertThat(metrics.macroF1()).isEqualTo(0.0);
		assertThat(metrics.perType()).hasSize(EntityType.values().length);
		assertThatThrownBy(() -> metrics.perType().remove(EntityType.PERSON))
				.isInstanceOf(UnsupportedOperationException.class);
	}
}
