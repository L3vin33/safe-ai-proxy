package de.safeaiproxy.infrastructure.session;

import de.safeaiproxy.application.ProxySession;
import de.safeaiproxy.application.SessionStore;
import de.safeaiproxy.infrastructure.config.SessionProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe, RAM-only {@link SessionStore} with sliding TTL and oldest-first capacity eviction.
 * Never logs plaintext inputs, original values, or pseudonym mappings.
 */
@Component
public final class InMemorySessionStore implements SessionStore {

	private static final Logger log = LoggerFactory.getLogger(InMemorySessionStore.class);

	private final ReentrantLock lock = new ReentrantLock();
	private final LinkedHashMap<UUID, StoredEntry> entries = new LinkedHashMap<>(64, 0.75f, true);
	private final Duration ttl;
	private final int maxSessions;
	private final Clock clock;

	public InMemorySessionStore(SessionProperties properties, Clock clock) {
		Objects.requireNonNull(properties, "properties must not be null");
		this.ttl = properties.ttl();
		this.maxSessions = properties.maxSessions();
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	@Override
	public Optional<ProxySession> findById(UUID id) {
		if (id == null) {
			return Optional.empty();
		}
		lock.lock();
		try {
			Instant now = clock.instant();
			StoredEntry entry = entries.get(id);
			if (entry == null) {
				return Optional.empty();
			}
			if (isExpired(entry, now)) {
				entries.remove(id);
				log.debug("Expired RAM session evicted on lookup (active={})", entries.size());
				return Optional.empty();
			}
			ProxySession refreshed = entry.session().withLastAccessedAt(now);
			entries.put(id, new StoredEntry(refreshed, now));
			return Optional.of(refreshed);
		} finally {
			lock.unlock();
		}
	}

	@Override
	public void save(ProxySession session) {
		Objects.requireNonNull(session, "session must not be null");
		lock.lock();
		try {
			Instant now = clock.instant();
			purgeExpiredLocked(now);
			if (!entries.containsKey(session.id())) {
				evictOldestLocked();
			}
			ProxySession stamped = session.withLastAccessedAt(now);
			entries.put(session.id(), new StoredEntry(stamped, now));
		} finally {
			lock.unlock();
		}
	}

	@Override
	public void deleteById(UUID id) {
		if (id == null) {
			return;
		}
		lock.lock();
		try {
			entries.remove(id);
		} finally {
			lock.unlock();
		}
	}

	@Override
	public int size() {
		lock.lock();
		try {
			purgeExpiredLocked(clock.instant());
			return entries.size();
		} finally {
			lock.unlock();
		}
	}

	private boolean isExpired(StoredEntry entry, Instant now) {
		return !now.isBefore(entry.lastAccessedAt().plus(ttl));
	}

	private void purgeExpiredLocked(Instant now) {
		Iterator<Map.Entry<UUID, StoredEntry>> iterator = entries.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, StoredEntry> mapEntry = iterator.next();
			if (isExpired(mapEntry.getValue(), now)) {
				iterator.remove();
			}
		}
	}

	private void evictOldestLocked() {
		Iterator<Map.Entry<UUID, StoredEntry>> iterator = entries.entrySet().iterator();
		while (entries.size() >= maxSessions && iterator.hasNext()) {
			iterator.next();
			iterator.remove();
			log.debug("Oldest RAM session evicted due to capacity cap (max={})", maxSessions);
		}
	}

	private record StoredEntry(ProxySession session, Instant lastAccessedAt) {
	}
}
