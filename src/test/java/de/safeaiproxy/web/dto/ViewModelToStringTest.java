package de.safeaiproxy.web.dto;

import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.engine.RehydrationResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ViewModelToStringTest {

	@Test
	void spanViewItemToStringOmitsPreviewText() {
		SpanViewItem item = new SpanViewItem(
				0,
				"SENSITIVE_SNIPPET_42",
				EntityType.SECRET,
				"Geheimnis / Token",
				DetectionSource.MANUAL,
				"Manuell",
				0,
				20,
				true
		);

		assertThat(item.toString())
				.contains("index=0")
				.contains("entityType=SECRET")
				.doesNotContain("SENSITIVE_SNIPPET_42");
	}

	@Test
	void workbenchViewModelToStringOmitsPlaintextAndOutputs() {
		SpanViewItem item = new SpanViewItem(
				0,
				"CLARA_SONDERFALL",
				EntityType.PERSON,
				"Person",
				DetectionSource.DETERMINISTIC,
				"Regel",
				0,
				16,
				true
		);
		WorkbenchViewModel vm = new WorkbenchViewModel(
				PolicyProfile.GDPR_STANDARD,
				"DSGVO-Standard",
				true,
				DetectionMode.DEMO,
				"Demo-Modus",
				false,
				"ORIGINAL_PLAINTEXT_SECRET",
				List.of(item),
				"PSEUDO_OUTPUT_TOKEN",
				Map.of(EntityType.PERSON, 1),
				1,
				new RehydrationResult("REHYDRATED_SECRET", 1, List.of())
		);

		assertThat(vm.toString())
				.contains("spanCount=1")
				.contains("placeholderCount=1")
				.contains("hasPseudonymizedText=true")
				.contains("hasRehydrationResult=true")
				.doesNotContain("CLARA_SONDERFALL")
				.doesNotContain("ORIGINAL_PLAINTEXT_SECRET")
				.doesNotContain("PSEUDO_OUTPUT_TOKEN")
				.doesNotContain("REHYDRATED_SECRET");
	}
}
