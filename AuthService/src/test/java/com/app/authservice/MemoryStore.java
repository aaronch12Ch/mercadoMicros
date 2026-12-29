package com.app.authservice;

import com.app.authservice.repository.TemporaryStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

class MemoryStore implements TemporaryStore {

    private record Entry(String value, Instant expiresAt) {
    }

    private final Map<String, Entry> entries = new HashMap<>();
    private final Clock clock;

    MemoryStore(Clock clock) {
        this.clock = clock;
    }

    synchronized void clear() {
        entries.clear();
    }

    @Override
    public synchronized void put(String key, String value, Duration ttl) {
        entries.put(key, new Entry(value, clock.instant().plus(ttl)));
    }

    @Override
    public synchronized void raise(String key, long value, Duration ttl) {
        if (get(key).map(Long::parseLong).orElse(Long.MIN_VALUE) <= value) {
            put(key, String.valueOf(value), ttl);
        }
    }

    @Override
    public synchronized Optional<String> get(String key) {
        var entry = entries.get(key);
        if (entry == null || !entry.expiresAt().isAfter(clock.instant())) {
            entries.remove(key);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    @Override
    public synchronized boolean delete(String key) {
        boolean existed = get(key).isPresent();
        entries.remove(key);
        return existed;
    }

    @Override
    public synchronized long increment(String key, Duration ttl) {
        var current = get(key);
        if (current.isEmpty()) {
            put(key, "1", ttl);
            return 1;
        }
        long next = Long.parseLong(current.get()) + 1;
        entries.put(key, new Entry(String.valueOf(next), entries.get(key).expiresAt()));
        return next;
    }

    @Override
    public synchronized void decrement(String key) {
        get(key).ifPresent(value -> entries.put(key,
                new Entry(String.valueOf(Long.parseLong(value) - 1), entries.get(key).expiresAt())));
    }

    @Override
    public synchronized void expire(String key, Duration ttl) {
        get(key).ifPresent(value -> put(key, value, ttl));
    }

    @Override
    public synchronized Duration timeToLive(String key) {
        return get(key).map(value -> Duration.between(clock.instant(), entries.get(key).expiresAt()))
                .orElse(Duration.ZERO);
    }
}
