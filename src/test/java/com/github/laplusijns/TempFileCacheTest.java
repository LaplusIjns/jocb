package com.github.laplusijns;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * {@link TempFileCache} 的到期與刪除語意測試。
 *
 * <p>這裡刻意用很短的 TTL（300ms）驗證「到期後 get 會回 null」、「清單不再包含」， 避免依賴 Caffeine 內部的清除時機（測試中一律以實際時間判定）。
 */
class TempFileCacheTest {

    private static TempFileCache cache(final long value, final TimeUnit unit) {
        final JocbProperties properties = new JocbProperties();
        properties.getTempFileTimeout().setValue(value);
        properties.getTempFileTimeout().setUnit(unit);
        properties.getTempFileTimeout().setMaxSize(8);
        return new TempFileCache(properties);
    }

    private static TempFileObject file(final String id, final long ttlMillis) {
        final long now = System.currentTimeMillis();
        return new TempFileObject(id, "a.txt", "hi".getBytes(), 2, "text/plain", now, now + ttlMillis);
    }

    @Test
    void getReturnsFileBeforeExpiry() {
        final TempFileCache cache = cache(10, TimeUnit.MINUTES);
        cache.put("id-1", file("id-1", cache.ttlMillis()));

        assertThat(cache.get("id-1")).isNotNull();
        assertThat(cache.all()).hasSize(1);
    }

    @Test
    void getReturnsNullAfterExpiry() throws InterruptedException {
        final TempFileCache cache = cache(300, TimeUnit.MILLISECONDS);
        cache.put("id-2", file("id-2", cache.ttlMillis()));

        Thread.sleep(500L);

        // 惰性清除或定期清除都無所謂，快取對外一律視為不存在
        assertThat(cache.get("id-2")).isNull();
        assertThat(cache.all()).isEmpty();
    }

    @Test
    void deleteIsIdempotent() {
        final TempFileCache cache = cache(10, TimeUnit.MINUTES);
        cache.put("id-3", file("id-3", cache.ttlMillis()));

        assertThat(cache.delete("id-3")).isTrue();
        assertThat(cache.delete("id-3")).isFalse();
        assertThat(cache.get("id-3")).isNull();
    }

    @Test
    void purgeExpiredRemovesOldEntries() throws InterruptedException {
        final TempFileCache cache = cache(300, TimeUnit.MILLISECONDS);
        cache.put("id-4", file("id-4", cache.ttlMillis()));
        cache.put("id-5", file("id-5", 60_000L));

        Thread.sleep(400L);
        cache.purgeExpired();

        assertThat(cache.get("id-4")).isNull();
        assertThat(cache.get("id-5")).isNotNull();
    }
}
