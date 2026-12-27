package de.safeaiproxy.infrastructure.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.safeaiproxy.application.EvalDatasetCase;
import de.safeaiproxy.application.EvalDatasetProvider;
import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads and validates the synthetic classpath evaluation dataset once into an immutable list.
 */
@Component
public final class ClasspathEvalDatasetProvider implements EvalDatasetProvider {

	static final String DEFAULT_RESOURCE_PATH = "/eval/synthetic-eval-dataset.json";

	private final List<EvalDatasetCase> cachedCases;

	@Autowired
	public ClasspathEvalDatasetProvider(ObjectMapper objectMapper) {
		this(objectMapper, DEFAULT_RESOURCE_PATH);
	}

	ClasspathEvalDatasetProvider(ObjectMapper objectMapper, String resourcePath) {
		this.cachedCases = loadAndValidate(objectMapper, resourcePath);
	}

	@Override
	public List<EvalDatasetCase> loadCases() {
		return cachedCases;
	}

	private static List<EvalDatasetCase> loadAndValidate(ObjectMapper objectMapper, String resourcePath) {
		try (InputStream in = ClasspathEvalDatasetProvider.class.getResourceAsStream(resourcePath)) {
			if (in == null) {
				throw new IllegalStateException("Evaluation dataset resource not found: " + resourcePath);
			}
			RawDataset raw = objectMapper.readValue(in, RawDataset.class);
			if (raw == null || raw.cases() == null || raw.cases().isEmpty()) {
				throw new IllegalStateException("Evaluation dataset is empty");
			}
			List<EvalDatasetCase> result = new ArrayList<>(raw.cases().size());
			for (RawCase rawCase : raw.cases()) {
				String text = rawCase.text();
				List<TextSpan> spans = new ArrayList<>(rawCase.expectedSpans().size());
				for (RawSpan rawSpan : rawCase.expectedSpans()) {
					if (rawSpan.start() < 0 || rawSpan.end() > text.length() || rawSpan.start() >= rawSpan.end()) {
						throw new IllegalStateException("Invalid span bounds in eval case " + rawCase.id());
					}
					String actual = text.substring(rawSpan.start(), rawSpan.end());
					if (!actual.equals(rawSpan.expectedText())) {
						throw new IllegalStateException(
								"Span text mismatch in eval case " + rawCase.id()
										+ " at [" + rawSpan.start() + "," + rawSpan.end() + ")"
						);
					}
					EntityType type = EntityType.valueOf(rawSpan.entityType());
					spans.add(new TextSpan(rawSpan.start(), rawSpan.end(), type, DetectionSource.MANUAL));
				}
				result.add(new EvalDatasetCase(rawCase.id(), rawCase.title(), text, spans));
			}
			return List.copyOf(result);
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to read evaluation dataset", ex);
		}
	}

	private record RawDataset(List<RawCase> cases) {
	}

	private record RawCase(String id, String title, String text, List<RawSpan> expectedSpans) {
	}

	private record RawSpan(int start, int end, String entityType, String expectedText) {
	}
}
