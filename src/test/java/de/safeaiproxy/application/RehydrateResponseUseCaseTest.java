package de.safeaiproxy.application;

import de.safeaiproxy.domain.EntityType;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.domain.engine.RehydrationResult;
import de.safeaiproxy.domain.engine.Rehydrator;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RehydrateResponseUseCaseTest {

	@Test
	void rehydratesKnownPlaceholdersAndReportsHallucinatedOnes() {
		UUID id = UUID.randomUUID();
		Map<UUID, ProxySession> map = new HashMap<>();
		map.put(id, new ProxySession(
				id,
				"Max Mustermann",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DEMO,
				false,
				List.of(),
				List.of(),
				"[PERSON_1]",
				Map.of("[PERSON_1]", "Max Mustermann"),
				Map.of(EntityType.PERSON, 1),
				Instant.EPOCH,
				null,
				0
		));

		SessionStore store = mapStore(map);
		RehydrateResponseUseCase useCase = new RehydrateResponseUseCase(store, new Rehydrator());

		RehydrationResult result = useCase.rehydrate(id, "Hallo [PERSON_1], bitte frage [PERSON_99].");

		assertThat(result.rehydratedText()).isEqualTo("Hallo Max Mustermann, bitte frage [PERSON_99].");
		assertThat(result.replacedCount()).isEqualTo(1);
		assertThat(result.unknownPlaceholders()).containsExactly("[PERSON_99]");
	}

	@Test
	void throwsSessionNotFoundWhenSessionMissing() {
		SessionStore store = mapStore(new HashMap<>());
		RehydrateResponseUseCase useCase = new RehydrateResponseUseCase(store, new Rehydrator());

		assertThatThrownBy(() -> useCase.rehydrate(UUID.randomUUID(), "Hallo [PERSON_1]"))
				.isInstanceOf(SessionNotFoundException.class);
		assertThatThrownBy(() -> useCase.rehydrate(null, "Hallo"))
				.isInstanceOf(SessionNotFoundException.class);
	}

	private static SessionStore mapStore(Map<UUID, ProxySession> map) {
		return new SessionStore() {
			@Override
			public Optional<ProxySession> findById(UUID id) {
				return Optional.ofNullable(map.get(id));
			}

			@Override
			public void save(ProxySession session) {
				map.put(session.id(), session);
			}

			@Override
			public void deleteById(UUID id) {
				map.remove(id);
			}

			@Override
			public int size() {
				return map.size();
			}
		};
	}
}
