package de.safeaiproxy.domain.engine;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic resolver for overlapping {@link TextSpan} candidates.
 * <p>
 * Conflict resolution priority (strict descending):
 * <ol>
 *   <li><b>Source priority:</b> {@code MANUAL > DETERMINISTIC > LLM}
 *       ({@link DetectionSource#priority()} higher wins).</li>
 *   <li><b>Length:</b> longer span ({@link TextSpan#length()}) wins.</li>
 *   <li><b>Start position:</b> smaller {@link TextSpan#start()} wins.</li>
 *   <li><b>Entity type:</b> smaller {@link EntityType#ordinal()} wins.</li>
 * </ol>
 * Algorithm:
 * <ul>
 *   <li>Validate {@code candidates != null} (throw {@link NullPointerException}),
 *       {@code textLength >= 0} (throw {@link IllegalArgumentException}), and that every element
 *       is non-null ({@link NullPointerException}) with {@code end <= textLength}
 *       ({@link IllegalArgumentException}).</li>
 *   <li>Sort a defensive copy by priority order above.</li>
 *   <li>Greedily accept each span iff it does NOT overlap any already-accepted span.</li>
 *   <li>Sort the accepted spans strictly ascending by {@code start} and return an immutable list.</li>
 * </ul>
 */
public final class SpanMerger {

	/**
	 * Merges candidate spans into a deterministic, non-overlapping, start-sorted immutable list.
	 *
	 * @param candidates candidate spans (non-null; elements non-null)
	 * @param textLength length of the underlying source text ({@code >= 0})
	 * @return immutable non-overlapping list sorted ascending by {@link TextSpan#start()}
	 * @throws NullPointerException if {@code candidates} or any element is {@code null}
	 * @throws IllegalArgumentException if {@code textLength < 0} or any span exceeds {@code textLength}
	 */
	public List<TextSpan> merge(List<TextSpan> candidates, int textLength) {
		Objects.requireNonNull(candidates, "candidates must not be null");
		if (textLength < 0) {
			throw new IllegalArgumentException("textLength must be >= 0");
		}

		// Defensive copy with per-element validation
		List<TextSpan> copy = new ArrayList<>();
		for (TextSpan span : candidates) {
			Objects.requireNonNull(span, "span must not be null");
			if (span.end() > textLength) {
				throw new IllegalArgumentException("span end exceeds textLength");
			}
			copy.add(span);
		}

		if (copy.isEmpty()) {
			return List.of();
		}

		// Sort by strict conflict priority:
		// 1. source.priority() descending
		// 2. length() descending
		// 3. start() ascending
		// 4. entityType().ordinal() ascending
		copy.sort(Comparator
				.comparingInt((TextSpan s) -> -s.source().priority())
				.thenComparingInt(s -> -s.length())
				.thenComparingInt(s -> s.start())
				.thenComparingInt(s -> s.entityType().ordinal()));

		// Greedily accept spans that do not overlap any already-accepted span
		List<TextSpan> accepted = new ArrayList<>();
		for (TextSpan span : copy) {
			boolean overlaps = false;
			for (TextSpan a : accepted) {
				if (span.overlaps(a)) {
					overlaps = true;
					break;
				}
			}
			if (!overlaps) {
				accepted.add(span);
			}
		}

		// Sort accepted spans strictly ascending by start and return immutable list
		accepted.sort(Comparator.comparingInt(TextSpan::start));
		return List.copyOf(accepted);
	}
}
