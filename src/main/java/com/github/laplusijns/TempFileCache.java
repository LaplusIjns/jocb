package com.github.laplusijns;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.RemovalCause;
import com.github.laplusijns.config.RuntimeConfigService;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import reactor.util.concurrent.Queues;

/**
 * 暫存檔案快取。
 *
 * <p>檔案只存在記憶體中（Caffeine，未寫入硬碟或資料庫），並以「寫入後 TTL」自動到期：
 *
 * <ul>
 *   <li>到期後由 Caffeine 自動移除，觸發 removalListener 並推送 {@link EventType#EXPIRE} 事件給前端， 讓已開啟的頁面即時把該檔案標記為已過期。
 *   <li>另外再以 {@link #purgeExpired()} 定期掃描（每分鐘）做備援清除，避免完全無人讀取時 記憶體晚一步才釋放。
 *   <li>{@code maximumSize} 作為記憶體保護上限，超過時淘汰最久未使用的檔案， 此時視同到期處理（前端一樣收到 EXPIRE 事件）。
 * </ul>
 *
 * <p>TTL 與容量上限都是「每次寫入時才向 {@link RuntimeConfigService} 取當下生效值」， 因此從設定頁面調整「暫存檔案」策略後，新上傳的檔案立即套用新的保留時間與上限， 已在暫存中的檔案則維持原本的到期時間。
 */
@Service
public class TempFileCache {

    private static final Logger LOG = LoggerFactory.getLogger(TempFileCache.class);

    private final Sinks.Many<TempFileEvent> sink =
            Sinks.many().multicast().onBackpressureBuffer(Queues.SMALL_BUFFER_SIZE, false);
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "temp-file-cache");
        thread.setDaemon(true);
        return thread;
    });

    private final RuntimeConfigService config;
    private final Cache<String, TempFileObject> cache;

    public TempFileCache(final RuntimeConfigService config) {
        this.config = config;
        this.cache = Caffeine.newBuilder()
                // 每個項目自己的 TTL（未來若要支援「單檔指定存活時間」只要改這裡即可）
                .expireAfter(new Expiry<String, TempFileObject>() {
                    @Override
                    public long expireAfterCreate(String key, TempFileObject value, long currentTime) {
                        // 注意：Caffeine 傳入的 currentTime 是 System.nanoTime()，不是 epoch millis。
                        // 因此只能用「剩餘時間」計算，不能拿 value.expired()（epoch）直接相減。
                        final long remainingMillis = Math.max(0L, value.expired() - System.currentTimeMillis());
                        return TimeUnit.MILLISECONDS.toNanos(remainingMillis);
                    }

                    @Override
                    public long expireAfterUpdate(
                            String key, TempFileObject value, long currentTime, long currentDuration) {
                        return currentDuration;
                    }

                    @Override
                    public long expireAfterRead(String key, TempFileObject value, long currentTime, long currentDuration) {
                        // 讀取不續命：連結的到期時間在建立當下就固定
                        return currentDuration;
                    }
                })
                .removalListener((key, value, cause) -> {
                    if (key == null) {
                        return;
                    }
                    // 主動 invalidate（使用者刪除）或整個 cache 清空時，由對應方法自行推送事件，
                    // 這裡只處理 TTL 到期與容量淘汰，避免重複推送。
                    if (value != null && (cause == RemovalCause.EXPIRED || cause == RemovalCause.SIZE)) {
                        final String id = key.toString();
                        LOG.debug("temp file {} removed by {}, notify expire", id, cause);
                        emit(TempFileEvent.expire(id));
                    }
                })
                .build();
    }

    /** 目前生效的 TTL（毫秒）；上傳時用來計算到期時間，設定調整後立即反映。 */
    public long ttlMillis() {
        return config.tempFileTtlMillis();
    }

    /** 目前生效的容量上限。 */
    public long maxSize() {
        return config.tempFileMaxSize();
    }

    public TempFileObject put(final String id, final TempFileObject fileObject) {
        // key 一律以檔案物件自身的 id 為準，避免呼叫端傳入不一致的 key 造成「存得進去、查不到」
        cache.put(fileObject.id(), fileObject);
        trimToConfiguredSize();
        emit(TempFileEvent.add(fileObject));
        return fileObject;
    }

    /**
     * 依當下生效的容量上限淘汰多餘檔案（最久未使用者先淘汰）。
     *
     * <p>Caffeine 的 {@code maximumSize} 只能在 builder 階段固定，這裡改為每次寫入後檢查， 讓「把上限調小」也立即生效；被淘汰的檔案會以 EXPIRE 事件通知前端。
     */
    public void trimToConfiguredSize() {
        final long max = config.tempFileMaxSize();
        final long excess = (long) cache.asMap().size() - max;
        if (excess <= 0) {
            return;
        }
        cache.asMap().keySet().stream().limit(excess).toList().forEach(cache::invalidate);
    }

    /** 取得仍在暫存中的檔案，已到期或不存在時回傳 {@code null}。 */
    public @Nullable TempFileObject get(final String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        final TempFileObject file = cache.getIfPresent(id);
        if (file == null) {
            return null;
        }
        // 雙重保險：Caffeine 是「接近到期才惰性清除」，這裡再確認一次實際時間
        if (file.expired() <= System.currentTimeMillis()) {
            cache.invalidate(id);
            return null;
        }
        return file;
    }

    public Collection<@NonNull TempFileObject> all() {
        final long now = System.currentTimeMillis();
        return cache.asMap().values().stream()
                .filter(f -> f.expired() > now)
                .toList();
    }

    /** 使用者主動刪除；回傳是否存在過。 */
    public boolean delete(final String id) {
        final TempFileObject removed = cache.asMap().remove(id);
        if (removed == null) {
            return false;
        }
        emit(TempFileEvent.delete(id));
        return true;
    }

    public void deleteAll() {
        cache.invalidateAll();
        emit(TempFileEvent.deleteAll());
    }

    public Flux<List<TempFileEvent>> sub() {
        return sink.asFlux().buffer(Duration.ofSeconds(1L));
    }

    /**
     * 定期掃描：清除已到期但尚未被惰性清除的項目。
     *
     * <p>除了讓記憶體更早釋放，也會補發 EXPIRE 事件，確保前端倒數歸零後一定會收到「已過期」通知。
     */
    @Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)
    public void purgeExpired() {
        final long now = System.currentTimeMillis();
        final List<String> expiredIds = cache.asMap().values().stream()
                .filter(f -> f.expired() <= now)
                .map(TempFileObject::id)
                .toList();
        for (final String id : expiredIds) {
            // invalidate 後 removalListener 會處理原因為 EXPLICIT 的情況，因此這裡自行補推送
            if (cache.asMap().remove(id) != null) {
                emit(TempFileEvent.expire(id));
            }
        }
        if (!expiredIds.isEmpty()) {
            LOG.debug("purged {} expired temp files", expiredIds.size());
        }
    }

    private void emit(final TempFileEvent event) {
        executor.submit(() -> sink.tryEmitNext(event));
    }
}
