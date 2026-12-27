package de.safeaiproxy.web.dto;

import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;

/**
 * View model entry representing one detected span in the human-in-the-loop review table.
 *
 * @param index zero-based index in the session's detected span list
 * @param previewText exact text snippet extracted from the original text
 * @param entityType entity type
 * @param entityTypeLabelDe German display label for the entity type
 * @param source detection source
 * @param sourceLabelDe German display label for the detection source
 * @param start inclusive start offset
 * @param end exclusive end offset
 * @param selected whether the checkbox is pre-selected
 */
public record SpanViewItem(
		int index,
		String previewText,
		EntityType entityType,
		String entityTypeLabelDe,
		DetectionSource source,
		String sourceLabelDe,
		int start,
		int end,
		boolean selected
) {
	/**
	 * Formats strictly non-sensitive metadata without {@code previewText}.
	 *
	 * @return metadata-only string representation
	 */
	@Override
	public String toString() {
		return "SpanViewItem{"
				+ "index=" + index
				+ ", entityType=" + entityType
				+ ", source=" + source
				+ ", start=" + start
				+ ", end=" + end
				+ ", selected=" + selected
				+ '}';
	}
}
