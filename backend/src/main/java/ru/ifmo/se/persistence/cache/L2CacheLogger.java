package ru.ifmo.se.persistence.cache;

import org.eclipse.persistence.internal.identitymaps.CacheKey;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class L2CacheLogger {
    private static final String HIT_LABEL = "L2 hit";
    private static final String MISS_LABEL = "L2 miss";

    private final ThreadLocal<List<String>> currentAccesses = new ThreadLocal<>();

    public void beginTracking() {
        currentAccesses.set(new ArrayList<>());
    }

    public boolean isTracking() {
        return currentAccesses.get() != null;
    }

    public <T> T recordValue(Class<?> entityClass, Object primaryKey, T value) {
        record(entityClass, primaryKey, value != null);
        return value;
    }

    public void recordKey(Class<?> entityClass, Object primaryKey, CacheKey cacheKey) {
        boolean hit = cacheKey != null
                && cacheKey.getInvalidationState() != CacheKey.CACHE_KEY_INVALID
                && cacheKey.getObject() != null;
        record(entityClass, primaryKey, hit);
    }

    public List<String> finishTracking() {
        List<String> accesses = currentAccesses.get();
        currentAccesses.remove();
        return accesses != null ? accesses : Collections.emptyList();
    }

    private void record(Class<?> entityClass, Object primaryKey, boolean hit) {
        List<String> accesses = currentAccesses.get();
        if (accesses != null && entityClass != null) {
            String target = primaryKey != null
                    ? String.format("%s (id=%s)", entityClass.getSimpleName(), primaryKey)
                    : entityClass.getSimpleName();
            accesses.add(String.format("[L2 Cache] %s: %s", target, hit ? HIT_LABEL : MISS_LABEL));
        }
    }
}
