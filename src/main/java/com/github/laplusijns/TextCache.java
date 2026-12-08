package com.github.laplusijns;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.laplusijns.config.RuntimeConfigService;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import reactor.util.concurrent.Queues;

@Service
public class TextCache {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Sinks.Many<TextCacheEvent> sink =
            Sinks.many().multicast().onBackpressureBuffer(Queues.SMALL_BUFFER_SIZE, false);

    private final RuntimeConfigService config;
    private final Cache<String, TextObject> fileCache;

    public TextCache(final RuntimeConfigService config) {
        this.config = config;
        // TTL 與容量上限改由 Expiry 在每次寫入時向 RuntimeConfigService 取「當下生效值」，
        // 因此設定頁面調整後，之後寫入的項目立即套用新的保留時間與上限，不需要重啟。
        this.fileCache = Caffeine.newBuilder()
                .expireAfter(new ConfigurableExpiry<String, TextObject>(key -> config.textTtlMillis()))
                .removalListener((key, value, cause) -> {
                    if (value != null && cause.wasEvicted()) {
                        executor.submit(() -> sink.tryEmitNext(TextCacheEvent.delete(key.toString())));
                    }
                })
                .build();
    }

    public void put(final TextObject textObject) {
        fileCache.put(textObject.text(), textObject);
        trimToConfiguredSize();
        executor.submit(() -> sink.tryEmitNext(TextCacheEvent.add(textObject)));
    }

    public void delete(final String text) {
        fileCache.invalidate(text);
        executor.submit(() -> sink.tryEmitNext(TextCacheEvent.delete(text)));
    }

    public Collection<@NonNull TextObject> keys() {
        return fileCache.asMap().values();
    }

    public Flux<List<TextCacheEvent>> sub() {
        return sink.asFlux().buffer(Duration.ofSeconds(1l));
    }

    public void deleteAllTexts() {
        fileCache.invalidateAll();
        executor.submit(() -> sink.tryEmitNext(TextCacheEvent.deleteAll()));
    }

    /** 目前生效的保留時間（毫秒），供端點回報給前端顯示倒數與說明。 */
    public long ttlMillis() {
        return config.textTtlMillis();
    }

    /** 目前生效的筆數上限。 */
    public long maxSize() {
        return config.textMaxSize();
    }

    /** 依當下生效的上限淘汰多餘筆數（最舊寫入者先淘汰），讓「調小上限」立即生效。 */
    public void trimToConfiguredSize() {
        final long max = config.textMaxSize();
        final long excess = (long) fileCache.asMap().size() - max;
        if (excess <= 0) {
            return;
        }
        fileCache.asMap().keySet().stream().limit(excess).toList().forEach(fileCache::invalidate);
    }
}
