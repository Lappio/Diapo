package com.slideshow.render;

import java.util.LinkedHashMap;
import java.util.function.Function;

/** Bounded access-order cache for a single renderer or view. Keys must cover all rendering inputs. */
public final class RenderCache<K, V> {
    private final LinkedHashMap<K, V> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final int capacity;

    public RenderCache(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Cache capacity must be positive");
        }
        this.capacity = capacity;
    }

    public synchronized V get(K key, Function<K, V> render) {
        V result = entries.computeIfAbsent(key, render);
        if (entries.size() > capacity) {
            entries.pollFirstEntry();
        }
        return result;
    }

    public synchronized void invalidate(K key) {
        entries.remove(key);
    }

    public synchronized void clear() {
        entries.clear();
    }
}
