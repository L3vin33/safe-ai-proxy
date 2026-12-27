package de.safeaiproxy.infrastructure.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.safeaiproxy.application.EvalDatasetCase;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.TextSpan;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ClasspathEvalDatasetProviderTest {

	private static final List<String> FORBIDDEN_TOKEN_PREFIXES = List.of(
			"ghp_",
			"gho_",
			"ghs_",
			"github_pat_",
			"AKIA",
			"AIza",
			"sk-proj-",
			"xoxb-",
			"eyJ",
			"BEGIN PRIVATE KEY",
			"BEGIN RSA PRIVATE KEY"
	);

	@Test
	void loadsSyntheticDatasetCoveringAllNineEntityTypesWithoutOverlaps() {
		ClasspathEvalDatasetProvider provider = new ClasspathEvalDatasetProvider(new ObjectMapper());
		List<EvalDatasetCase> cases = provider.loadCases();

		assertThat(cases).hasSizeBetween(10, 12);
		Set<EntityType> covered = EnumSet.noneOf(EntityType.class);

		for (EvalDatasetCase evalCase : cases) {
			List<TextSpan> spans = evalCase.groundTruthSpans();
			assertThat(spans).isNotEmpty();
			assertThat(evalCase.toString()).doesNotContain(evalCase.text());

			for (int i = 0; i < spans.size(); i++) {
				TextSpan current = spans.get(i);
				covered.add(current.entityType());
				assertThat(current.start()).isGreaterThanOrEqualTo(0);
				assertThat(current.end()).isLessThanOrEqualTo(evalCase.text().length());
				for (int j = i + 1; j < spans.size(); j++) {
					assertThat(current.overlaps(spans.get(j)))
							.as("Ground-truth spans in %s must not overlap", evalCase.id())
							.isFalse();
				}
			}
		}

		assertThat(covered).containsExactlyInAnyOrder(EntityType.values());
	}

	@Test
	void rawDatasetJsonContainsNoPushProtectionTriggerLiterals() throws IOException {
		String raw;
		try (InputStream in = getClass().getResourceAsStream(ClasspathEvalDatasetProvider.DEFAULT_RESOURCE_PATH)) {
			assertThat(in).isNotNull();
			raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		for (String forbidden : FORBIDDEN_TOKEN_PREFIXES) {
			assertThat(raw)
					.as("Eval dataset must not contain literal prefix/header '%s'", forbidden)
					.doesNotContain(forbidden);
		}
	}
}
