package com.github.laplusijns;

import com.github.benmanes.caffeine.cache.Expiry;
import java.util.concurrent.TimeUnit;
import java.util.function.ToLongFunction;

/**
 * 可熱調整的 Caffeine 到期策略。
 *
 * <p>標準的 {@code expireAfterWrite} 在 builder 建立當下就把 TTL 固定住，設定改了必須重建整個 Cache （等於清空所有暫存內容）。這裡改成在每次「寫入」時才向 {@link com.github.laplusijns.config.RuntimeConfigService} 取當下生效的 TTL，因此：
 *
 * <ul>
 *   <li>調整設定後，之後寫入的項目立刻套用新的 TTL。
 *   <li>已在快取中的項目維持原本的到期時間，不會因為改設定而被提前清掉或意外續命。
 * </ul>
 *
 * <p>容量上限不放在這裡：Caffeine 的 {@code maximumSize} 必須在 builder 階段決定， 因此各 Cache 會在寫入後呼叫 {@link CacheCapacityGuard#trim} 依當下的上限淘汰多餘項目。
 *
 * @param <K> key 型別
 * @param <V> value 型別
 */
class ConfigurableExpiry<K, V> implements Expiry<K, V> {

    /** 取目前生效的 TTL（毫秒）。 */
    private final ToLongFunction<K> ttlMillis;

    ConfigurableExpiry(final ToLongFunction<K> ttlMillis) {
        this.ttlMillis = ttlMillis;
    }

    @Override
    public long expireAfterCreate(final K key, final V value, final long currentTime) {
        return TimeUnit.MILLISECONDS.toNanos(Math.max(0L, ttlMillis.applyAsLong(key)));
    }

    @Override
    public long expireAfterUpdate(final K key, final V value, final long currentTime, final long currentDuration) {
        // 更新視為重新寫入：以當下的 TTL 重新計時
        return TimeUnit.MILLISECONDS.toNanos(Math.max(0L, ttlMillis.applyAsLong(key)));
    }

    @Override
    public long expireAfterRead(final K key, final V value, final long currentTime, final long currentDuration) {
        // 讀取不續命
        return currentDuration;
    }
}
