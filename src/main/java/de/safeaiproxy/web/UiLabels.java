package de.safeaiproxy.web;

import de.safeaiproxy.application.AuditSourceType;
import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.domain.DetectionSource;
import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;

import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Centralized German display labels for domain and application enums used in SSR views.
 */
public final class UiLabels {

	private UiLabels() {
	}

	public static String entityTypeLabelDe(EntityType type) {
		return switch (type) {
			case PERSON -> "Person";
			case ORGANIZATION -> "Organisation";
			case LOCATION -> "Ort";
			case EMAIL -> "E-Mail";
			case IBAN -> "IBAN";
			case PHONE -> "Telefon";
			case IP_ADDRESS -> "IP-Adresse";
			case SECRET -> "Geheimnis / Token";
			case INSURANCE_ID -> "Versicherten-Nr.";
		};
	}

	public static String sourceLabelDe(DetectionSource source) {
		return switch (source) {
			case MANUAL -> "Manuell";
			case DETERMINISTIC -> "Regel";
			case LLM -> "KI-Modell";
		};
	}

	public static String detectionModeLabelDe(DetectionMode mode) {
		return mode.displayNameDe();
	}

	public static String auditSourceTypeLabelDe(AuditSourceType sourceType) {
		return switch (sourceType) {
			case TEXT -> "Text";
			case PDF -> "PDF";
		};
	}

	public static String policyEnabledTypesSummaryDe(PolicyProfile profile) {
		return profile.enabledTypes().stream()
				.map(UiLabels::entityTypeLabelDe)
				.collect(Collectors.joining(", "));
	}

	public static Map<EntityType, String> allEntityTypeLabelsDe() {
		EnumMap<EntityType, String> map = new EnumMap<>(EntityType.class);
		for (EntityType type : EntityType.values()) {
			map.put(type, entityTypeLabelDe(type));
		}
		return map;
	}

	public static Map<PolicyProfile, String> allPolicyTypeSummariesDe() {
		EnumMap<PolicyProfile, String> map = new EnumMap<>(PolicyProfile.class);
		for (PolicyProfile profile : PolicyProfile.values()) {
			map.put(profile, policyEnabledTypesSummaryDe(profile));
		}
		return map;
	}
}
