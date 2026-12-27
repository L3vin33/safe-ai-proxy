package de.safeaiproxy.application;

import de.safeaiproxy.domain.PolicyProfile;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeleteSessionUseCaseTest {

	@Test
	void deletesExistingSessionImmediatelyAndIgnoresNullId() {
		UUID id = UUID.randomUUID();
		Map<UUID, ProxySession> map = new HashMap<>();
		map.put(id, new ProxySession(
				id,
				"Test",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DETERMINISTIC,
				false,
				List.of(),
				List.of(),
				null,
				Map.of(),
				Map.of(),
				Instant.EPOCH,
				null,
				0
		));

		SessionStore store = new SessionStore() {
			@Override
			public Optional<ProxySession> findById(UUID key) {
				return Optional.ofNullable(map.get(key));
			}

			@Override
			public void save(ProxySession session) {
				map.put(session.id(), session);
			}

			@Override
			public void deleteById(UUID key) {
				map.remove(key);
			}

			@Override
			public int size() {
				return map.size();
			}
		};

		DeleteSessionUseCase useCase = new DeleteSessionUseCase(store);
		useCase.delete(null);
		assertThat(store.size()).isEqualTo(1);

		useCase.delete(id);
		assertThat(store.size()).isZero();
		assertThat(store.findById(id)).isEmpty();
	}
}
