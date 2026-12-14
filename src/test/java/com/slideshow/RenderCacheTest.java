package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.slideshow.render.RenderCache;
import org.junit.jupiter.api.Test;

class RenderCacheTest {
    @Test
    void evictsLeastRecentlyUsedEntryAndHonorsInvalidation() {
        var cache = new RenderCache<String, Object>(2);
        Object first = cache.get("A", key -> new Object());
        Object second = cache.get("B", key -> new Object());
        assertSame(first, cache.get("A", key -> new Object()));
        cache.get("C", key -> new Object());
        assertSame(first, cache.get("A", key -> new Object()));
        assertNotSame(second, cache.get("B", key -> new Object()));
        cache.invalidate("A");
        Object updated = cache.get("A", key -> new Object());
        assertNotSame(first, updated);
        cache.clear();
        assertNotSame(updated, cache.get("A", key -> new Object()));
    }
}
