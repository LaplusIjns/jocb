package com.github.laplusijns;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.laplusijns.config.ConfigKey;
import com.github.laplusijns.config.RuntimeConfigService;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link TempFileCache} 的到期與刪除語意測試。
 *
 * <p>這裡刻意用很短的 TTL（300ms）驗證「到期後 get 會回 null」、「清單不再包含」， 避免依賴 Caffeine 內部的清除時機（測試中一律以實際時間判定）。
 *
 * <p>另外也驗證「設定調整後不需重建 Cache 即生效」，也就是熱配置的核心行為。
 */
class TempFileCacheTest {

    @TempDir
    Path tempDir;

    private static JocbProperties properties(final long value, final TimeUnit unit, final long maxSize) {
        final JocbProperties properties = new JocbProperties();
        properties.getTempFileTimeout().setValue(value);
        properties.getTempFileTimeout().setUnit(unit);
        properties.getTempFileTimeout().setMaxSize(maxSize);
        return properties;
    }

    private RuntimeConfigService config(final long value, final TimeUnit unit, final long maxSize) {
        return new RuntimeConfigService(
                properties(value, unit, maxSize), tempDir.resolve("runtime-config.properties").toString());
    }

    private TempFileCache cache(final long value, final TimeUnit unit) {
        return new TempFileCache(config(value, unit, 8));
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

    @Test
    void ttlFollowsRuntimeConfigWithoutRestart() {
        final RuntimeConfigService config = config(10, TimeUnit.MINUTES, 8);
        final TempFileCache cache = new TempFileCache(config);
        assertThat(cache.ttlMillis()).isEqualTo(TimeUnit.MINUTES.toMillis(10));

        // 模擬設定頁面把「暫存檔案」策略改成 2 小時：同一個 Cache 實例立即反映
        config.apply(Map.of(
                ConfigKey.TEMP_FILE_TIMEOUT_VALUE, "2", ConfigKey.TEMP_FILE_TIMEOUT_UNIT, "HOURS"));

        assertThat(cache.ttlMillis()).isEqualTo(TimeUnit.HOURS.toMillis(2));
    }

    @Test
    void loweringMaxSizeEvictsExcessOnNextWrite() {
        final RuntimeConfigService config = config(10, TimeUnit.MINUTES, 8);
        final TempFileCache cache = new TempFileCache(config);

        for (int i = 0; i < 5; i++) {
            cache.put("f" + i, file("f" + i, 60_000L));
        }
        assertThat(cache.all()).hasSize(5);

        // 上限調小後，下一次寫入即淘汰多餘項目（不需要重啟或重建 Cache）
        config.apply(Map.of(ConfigKey.TEMP_FILE_TIMEOUT_MAX_SIZE, "2"));
        cache.put("f5", file("f5", 60_000L));

        assertThat(cache.all()).hasSize(2);
    }
}
