package de.safeaiproxy.domain.evaluation;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Computes Strict Exact Match and strict 1:1 Overlap Match evaluation metrics.
 * <p>
 * Rules:
 * <ul>
 *   <li><b>Validation:</b> Rejects {@code null} lists or {@code null} span elements
 *       ({@link NullPointerException}).</li>
 *   <li><b>Strict Exact Match (per {@link EntityType}):</b> Matches a ground-truth span and a
 *       predicted span 1:1 iff {@code start}, {@code end}, and {@code entityType} are equal
 *       (ignoring {@code DetectionSource}).</li>
 *   <li><b>Overlap Match (per {@link EntityType}):</b> Two spans overlap iff
 *       {@code Math.max(gt.start, pred.start) < Math.min(gt.end, pred.end)}.
 *       Build all overlapping {@code (gtIdx, predIdx)} pairs and sort deterministically by:
 *       <ol>
 *         <li>{@code overlapLen = min(gt.end, pred.end) - max(gt.start, pred.start)} descending</li>
 *         <li>{@code iou = overlapLen / (double) (max(gt.end, pred.end) - min(gt.start, pred.start))} descending</li>
 *         <li>{@code Math.abs(gt.start - pred.start)} ascending</li>
 *         <li>{@code gt.start} ascending</li>
 *         <li>{@code pred.start} ascending</li>
 *       </ol>
 *       Greedily assign pairs 1:1 so each ground-truth span and each predicted span is matched at most once.</li>
 *   <li><b>Zero-division rule:</b> Precision, recall, and F1 return {@code 0.0} (never {@code NaN})
 *       when their denominator is {@code 0}.</li>
 *   <li><b>perType &amp; macroF1:</b> {@code perType} contains all 9 {@link EntityType} values.
 *       {@code macroF1} is the arithmetic mean of {@code f1} over active types where
 *       {@code TP + FP + FN > 0} ({@code 0.0} if no active types exist).</li>
 * </ul>
 */
public final class EvaluationCalculator {

    /**
     * Evaluates predicted spans against ground-truth spans.
     *
     * @param groundTruth reference spans (non-null; elements non-null)
     * @param predicted predicted spans (non-null; elements non-null)
     * @return immutable {@link EvaluationReport} with strict and overlap metrics
     */
    public EvaluationReport evaluate(List<TextSpan> groundTruth, List<TextSpan> predicted) {
        Objects.requireNonNull(groundTruth, "groundTruth must not be null");
        Objects.requireNonNull(predicted, "predicted must not be null");
        for (TextSpan span : groundTruth) {
            Objects.requireNonNull(span, "groundTruth must not contain null spans");
        }
        for (TextSpan span : predicted) {
            Objects.requireNonNull(span, "predicted must not contain null spans");
        }

        Map<EntityType, List<TextSpan>> groundTruthByType = groupByType(groundTruth);
        Map<EntityType, List<TextSpan>> predictedByType = groupByType(predicted);

        EvaluationMetrics strict = computeMetrics(groundTruthByType, predictedByType, true);
        EvaluationMetrics overlap = computeMetrics(groundTruthByType, predictedByType, false);

        return new EvaluationReport(strict, overlap);
    }

    private Map<EntityType, List<TextSpan>> groupByType(List<TextSpan> spans) {
        Map<EntityType, List<TextSpan>> byType = new EnumMap<>(EntityType.class);
        for (EntityType type : EntityType.values()) {
            byType.put(type, new ArrayList<>());
        }
        for (TextSpan span : spans) {
            byType.get(span.entityType()).add(span);
        }
        return byType;
    }

    private EvaluationMetrics computeMetrics(
            Map<EntityType, List<TextSpan>> groundTruthByType,
            Map<EntityType, List<TextSpan>> predictedByType,
            boolean exactMatch) {
        Map<EntityType, EntityTypeMetrics> perType = new EnumMap<>(EntityType.class);
        int totalTruePositives = 0;
        int totalFalsePositives = 0;
        int totalFalseNegatives = 0;
        double macroF1Sum = 0.0;
        int activeTypeCount = 0;

        for (EntityType type : EntityType.values()) {
            List<TextSpan> groundTruth = groundTruthByType.get(type);
            List<TextSpan> predicted = predictedByType.get(type);
            int tp = exactMatch ? matchExact(groundTruth, predicted) : matchOverlap(groundTruth, predicted);
            int fp = predicted.size() - tp;
            int fn = groundTruth.size() - tp;
            double precision = ratio(tp, tp + fp);
            double recall = ratio(tp, tp + fn);
            double f1 = f1(precision, recall);

            perType.put(type, new EntityTypeMetrics(type, tp, fp, fn, precision, recall, f1));
            totalTruePositives += tp;
            totalFalsePositives += fp;
            totalFalseNegatives += fn;
            if (tp + fp + fn > 0) {
                macroF1Sum += f1;
                activeTypeCount++;
            }
        }

        double microPrecision = ratio(totalTruePositives, totalTruePositives + totalFalsePositives);
        double microRecall = ratio(totalTruePositives, totalTruePositives + totalFalseNegatives);
        double microF1 = f1(microPrecision, microRecall);
        double macroF1 = activeTypeCount == 0 ? 0.0 : macroF1Sum / activeTypeCount;

        return new EvaluationMetrics(
                totalTruePositives,
                totalFalsePositives,
                totalFalseNegatives,
                microPrecision,
                microRecall,
                microF1,
                macroF1,
                Map.copyOf(perType));
    }

    private int matchExact(List<TextSpan> groundTruth, List<TextSpan> predicted) {
        boolean[] predUsed = new boolean[predicted.size()];
        int tp = 0;
        for (TextSpan gt : groundTruth) {
            for (int j = 0; j < predicted.size(); j++) {
                if (predUsed[j]) {
                    continue;
                }
                TextSpan pred = predicted.get(j);
                if (gt.start() == pred.start() && gt.end() == pred.end()) {
                    predUsed[j] = true;
                    tp++;
                    break;
                }
            }
        }
        return tp;
    }

    private int matchOverlap(List<TextSpan> groundTruth, List<TextSpan> predicted) {
        List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i < groundTruth.size(); i++) {
            for (int j = 0; j < predicted.size(); j++) {
                if (overlaps(groundTruth.get(i), predicted.get(j))) {
                    pairs.add(new int[]{i, j});
                }
            }
        }

        pairs.sort((a, b) -> {
            TextSpan gtA = groundTruth.get(a[0]);
            TextSpan predA = predicted.get(a[1]);
            TextSpan gtB = groundTruth.get(b[0]);
            TextSpan predB = predicted.get(b[1]);

            int cmp = Integer.compare(overlapLength(gtB, predB), overlapLength(gtA, predA));
            if (cmp != 0) {
                return cmp;
            }
            cmp = Double.compare(iou(gtB, predB), iou(gtA, predA));
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(Math.abs(gtA.start() - predA.start()), Math.abs(gtB.start() - predB.start()));
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(gtA.start(), gtB.start());
            if (cmp != 0) {
                return cmp;
            }
            return Integer.compare(predA.start(), predB.start());
        });

        boolean[] gtUsed = new boolean[groundTruth.size()];
        boolean[] predUsed = new boolean[predicted.size()];
        int tp = 0;
        for (int[] pair : pairs) {
            if (!gtUsed[pair[0]] && !predUsed[pair[1]]) {
                gtUsed[pair[0]] = true;
                predUsed[pair[1]] = true;
                tp++;
            }
        }
        return tp;
    }

    private static boolean overlaps(TextSpan gt, TextSpan pred) {
        return Math.max(gt.start(), pred.start()) < Math.min(gt.end(), pred.end());
    }

    private static int overlapLength(TextSpan gt, TextSpan pred) {
        return Math.min(gt.end(), pred.end()) - Math.max(gt.start(), pred.start());
    }

    private static double iou(TextSpan gt, TextSpan pred) {
        int overlap = Math.min(gt.end(), pred.end()) - Math.max(gt.start(), pred.start());
        int union = Math.max(gt.end(), pred.end()) - Math.min(gt.start(), pred.start());
        return overlap / (double) union;
    }

    private static double ratio(int numerator, int denominator) {
        return denominator == 0 ? 0.0 : (double) numerator / denominator;
    }

    private static double f1(double precision, double recall) {
        return precision + recall == 0 ? 0.0 : 2.0 * precision * recall / (precision + recall);
    }
}
