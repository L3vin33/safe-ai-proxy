package de.safeaiproxy.web;

import de.safeaiproxy.application.AuditFilter;
import de.safeaiproxy.application.AuditRecord;
import de.safeaiproxy.application.DashboardMetrics;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.application.GetDashboardMetricsUseCase;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.web.dto.DashboardViewModel;
import de.safeaiproxy.web.dto.DashboardViewModel.AuditEntryRow;
import de.safeaiproxy.web.dto.DashboardViewModel.DistributionBarItem;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Read-only Spring MVC controller rendering aggregated zero-plaintext audit metrics.
 * Accepts filter parameters tolerantly as strings so unknown values fall back to "Alle" (HTTP 200).
 */
@Controller
public class DashboardController {

	private static final DateTimeFormatter UTC_FORMATTER =
			DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss").withZone(ZoneOffset.UTC);

	private final GetDashboardMetricsUseCase getDashboardMetricsUseCase;

	public DashboardController(GetDashboardMetricsUseCase getDashboardMetricsUseCase) {
		this.getDashboardMetricsUseCase = Objects.requireNonNull(
				getDashboardMetricsUseCase,
				"getDashboardMetricsUseCase must not be null"
		);
	}

	@GetMapping("/dashboard")
	public String dashboard(
			@RequestParam(name = "policy", required = false) String rawPolicy,
			@RequestParam(name = "mode", required = false) String rawMode,
			Model model
	) {
		PolicyProfile policyFilter = parseEnumOrNull(rawPolicy, PolicyProfile.class);
		DetectionMode modeFilter = parseEnumOrNull(rawMode, DetectionMode.class);

		AuditFilter filter = new AuditFilter(policyFilter, modeFilter);
		DashboardMetrics metrics = getDashboardMetricsUseCase.getMetrics(filter);

		model.addAttribute("vm", toViewModel(metrics, policyFilter, modeFilter));
		model.addAttribute("policyProfiles", PolicyProfile.values());
		model.addAttribute("detectionModes", DetectionMode.values());
		return "dashboard";
	}

	private static <E extends Enum<E>> E parseEnumOrNull(String raw, Class<E> enumType) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String normalized = raw.trim().toUpperCase(Locale.ROOT);
		try {
			return Enum.valueOf(enumType, normalized);
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static DashboardViewModel toViewModel(
			DashboardMetrics metrics,
			PolicyProfile selectedPolicy,
			DetectionMode selectedMode
	) {
		long totalEntitiesForBars = metrics.countsByEntityType().values().stream()
				.mapToLong(Long::longValue)
				.sum();

		List<DistributionBarItem> entityBars = new ArrayList<>();
		for (EntityType type : EntityType.values()) {
			long count = metrics.countsByEntityType().getOrDefault(type, 0L);
			entityBars.add(DistributionBarItem.of(UiLabels.entityTypeLabelDe(type), count, totalEntitiesForBars));
		}

		List<DistributionBarItem> modeBars = new ArrayList<>();
		for (DetectionMode mode : DetectionMode.values()) {
			long count = metrics.runsByDetectionMode().getOrDefault(mode, 0L);
			modeBars.add(DistributionBarItem.of(UiLabels.detectionModeLabelDe(mode), count, metrics.totalRuns()));
		}

		List<DistributionBarItem> policyBars = new ArrayList<>();
		for (PolicyProfile profile : PolicyProfile.values()) {
			long count = metrics.runsByPolicyProfile().getOrDefault(profile, 0L);
			policyBars.add(DistributionBarItem.of(profile.displayNameDe(), count, metrics.totalRuns()));
		}

		List<AuditEntryRow> rows = metrics.recentEntries().stream()
				.map(DashboardController::toAuditRow)
				.toList();

		String avgDurationDe = String.format(Locale.GERMAN, "%.1f ms", metrics.averageDurationMs());
		boolean filterActive = selectedPolicy != null || selectedMode != null;

		return new DashboardViewModel(
				metrics.totalRuns(),
				metrics.totalDetectedEntities(),
				metrics.totalManualEdits(),
				avgDurationDe,
				entityBars,
				modeBars,
				policyBars,
				rows,
				selectedPolicy == null ? "" : selectedPolicy.name(),
				selectedMode == null ? "" : selectedMode.name(),
				filterActive
		);
	}

	private static AuditEntryRow toAuditRow(AuditRecord record) {
		return new AuditEntryRow(
				UTC_FORMATTER.format(record.createdAt()) + " UTC",
				record.policyProfile().displayNameDe(),
				UiLabels.detectionModeLabelDe(record.detectionMode()),
				UiLabels.auditSourceTypeLabelDe(record.sourceType()),
				record.inputCharCount(),
				record.detectedEntityCount(),
				record.manualEditsCount(),
				record.durationMs()
		);
	}
}
