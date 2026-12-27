package de.safeaiproxy.infrastructure.session;

import de.safeaiproxy.application.DetectionMode;
import de.safeaiproxy.application.ProxySession;
import de.safeaiproxy.domain.PolicyProfile;
import de.safeaiproxy.infrastructure.config.SessionProperties;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemorySessionStoreTest {

	@Test
	void enforcesSlidingTtlUsingInjectableClock() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
		InMemorySessionStore store = new InMemorySessionStore(
				new SessionProperties(Duration.ofMinutes(30), 500),
				clock
		);

		ProxySession session = newSession(UUID.randomUUID(), clock.instant());
		store.save(session);

		// Access at +20m refreshes sliding TTL to +50m
		clock.advance(Duration.ofMinutes(20));
		assertThat(store.findById(session.id())).isPresent();

		// Still alive at +45m
		clock.advance(Duration.ofMinutes(25));
		assertThat(store.size()).isEqualTo(1);
		assertThat(store.findById(session.id())).isPresent();

		// Advance past TTL from last access (+30m)
		clock.advance(Duration.ofMinutes(30));
		assertThat(store.findById(session.id())).isEmpty();
		assertThat(store.size()).isZero();
	}

	@Test
	void evictsOldestAccessedSessionWhenCapacityIsExceeded() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
		InMemorySessionStore store = new InMemorySessionStore(
				new SessionProperties(Duration.ofMinutes(30), 3),
				clock
		);

		UUID s1 = UUID.randomUUID();
		UUID s2 = UUID.randomUUID();
		UUID s3 = UUID.randomUUID();
		UUID s4 = UUID.randomUUID();

		store.save(newSession(s1, clock.instant()));
		clock.advance(Duration.ofSeconds(10));
		store.save(newSession(s2, clock.instant()));
		clock.advance(Duration.ofSeconds(10));
		store.save(newSession(s3, clock.instant()));

		// Touch s1 so s2 becomes the oldest accessed entry
		clock.advance(Duration.ofSeconds(10));
		assertThat(store.findById(s1)).isPresent();

		clock.advance(Duration.ofSeconds(10));
		store.save(newSession(s4, clock.instant()));

		assertThat(store.size()).isEqualTo(3);
		assertThat(store.findById(s2)).isEmpty();
		assertThat(store.findById(s1)).isPresent();
		assertThat(store.findById(s3)).isPresent();
		assertThat(store.findById(s4)).isPresent();
	}

	@Test
	void purgesExpiredSessionsBeforeEvictingActiveSessions() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
		InMemorySessionStore store = new InMemorySessionStore(
				new SessionProperties(Duration.ofMinutes(30), 2),
				clock
		);

		UUID expired = UUID.randomUUID();
		UUID active = UUID.randomUUID();
		UUID newcomer = UUID.randomUUID();

		store.save(newSession(expired, clock.instant()));
		clock.advance(Duration.ofMinutes(20));
		store.save(newSession(active, clock.instant()));
		clock.advance(Duration.ofMinutes(15)); // expired is now 35m old, active is 15m old

		store.save(newSession(newcomer, clock.instant()));

		assertThat(store.size()).isEqualTo(2);
		assertThat(store.findById(expired)).isEmpty();
		assertThat(store.findById(active)).isPresent();
		assertThat(store.findById(newcomer)).isPresent();
	}

	@Test
	void enforcesDefault500CapacityAndSupportsImmediateDelete() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
		InMemorySessionStore store = new InMemorySessionStore(SessionProperties.defaults(), clock);

		UUID first = UUID.randomUUID();
		store.save(newSession(first, clock.instant()));
		for (int i = 1; i < 505; i++) {
			clock.advance(Duration.ofMillis(10));
			store.save(newSession(UUID.randomUUID(), clock.instant()));
		}
		assertThat(store.size()).isEqualTo(500);
		assertThat(store.findById(first)).isEmpty();

		UUID temp = UUID.randomUUID();
		store.save(newSession(temp, clock.instant()));
		store.deleteById(temp);
		assertThat(store.findById(temp)).isEmpty();
		store.deleteById(null);
		assertThat(store.findById(null)).isEmpty();
	}

	@Test
	void staysThreadSafeAndRespectsCapUnderConcurrentOperations() throws Exception {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-27T12:00:00Z"));
		int maxSessions = 50;
		InMemorySessionStore store = new InMemorySessionStore(
				new SessionProperties(Duration.ofMinutes(30), maxSessions),
				clock
		);

		int threadCount = 8;
		int opsPerThread = 200;
		ExecutorService pool = Executors.newFixedThreadPool(threadCount);
		CountDownLatch startLatch = new CountDownLatch(1);
		List<Future<?>> futures = new ArrayList<>();

		try {
			for (int t = 0; t < threadCount; t++) {
				futures.add(pool.submit(() -> {
					startLatch.await();
					for (int i = 0; i < opsPerThread; i++) {
						UUID id = UUID.randomUUID();
						store.save(newSession(id, clock.instant()));
						store.findById(id);
						if (i % 5 == 0) {
							store.deleteById(id);
						}
						assertThat(store.size()).isLessThanOrEqualTo(maxSessions);
					}
					return null;
				}));
			}
			startLatch.countDown();
			for (Future<?> future : futures) {
				future.get();
			}
		} finally {
			pool.shutdownNow();
		}

		assertThat(store.size()).isLessThanOrEqualTo(maxSessions);
	}

	@Test
	void rejectsInvalidSessionProperties() {
		assertThatThrownBy(() -> new SessionProperties(Duration.ZERO, 10))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SessionProperties(Duration.ofMinutes(-1), 10))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SessionProperties(Duration.ofMinutes(5), 0))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static ProxySession newSession(UUID id, Instant now) {
		return new ProxySession(
				id,
				"Synthetic input",
				PolicyProfile.GDPR_STANDARD,
				DetectionMode.DEMO,
				false,
				List.of(),
				List.of(),
				null,
				Map.of(),
				Map.of(),
				now,
				null,
				0
		);
	}

	private static final class MutableClock extends Clock {
		private final AtomicReference<Instant> current;

		MutableClock(Instant initial) {
			this.current = new AtomicReference<>(initial);
		}

		void advance(Duration duration) {
			current.updateAndGet(now -> now.plus(duration));
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return current.get();
		}
	}
}
