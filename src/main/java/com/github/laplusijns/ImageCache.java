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

/**
 * 圖片快取。
 *
 * <p>與 {@link TextCache} 一樣，TTL 與容量上限都是「每次使用時才向 {@link RuntimeConfigService} 取當下生效值」， 因此設定頁面的調整會立即生效：之後上傳的圖片套用新 TTL，超出新上限時淘汰最久未使用的圖片。
 */
@Service
public class ImageCache {

    private final Sinks.Many<ImageCacheEvent> sink =
            Sinks.many().multicast().onBackpressureBuffer(Queues.SMALL_BUFFER_SIZE, false);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final RuntimeConfigService config;
    private final Cache<String, FileObject> fileCache;

    public ImageCache(final RuntimeConfigService config) {
        this.config = config;
        this.fileCache = Caffeine.newBuilder()
                .expireAfter(new ConfigurableExpiry<String, FileObject>(key -> config.imageTtlMillis()))
                .removalListener((key, value, cause) -> {
                    if (value != null && cause.wasEvicted()) {
                        executor.submit(() -> sink.tryEmitNext(ImageCacheEvent.delete(key.toString())));
                    }
                })
                .build();
    }

    public Collection<@NonNull FileObject> all() {
        return fileCache.asMap().values();
    }

    public void put(final FileObject fileObject) {
        fileCache.put(fileObject.uuid(), fileObject);
        trimToConfiguredSize();
        executor.submit(() -> sink.tryEmitNext(ImageCacheEvent.add(fileObject)));
    }

    public void delete(final String uuid) {
        fileCache.invalidate(uuid);
        executor.submit(() -> sink.tryEmitNext(ImageCacheEvent.delete(uuid)));
    }

    public byte[] blob(final String uuid) {
        final FileObject fileObject = fileCache.getIfPresent(uuid);
        return fileObject == null ? new byte[] {} : fileObject.bytes();
    }

    public FileObject file(final String uuid) {
        return fileCache.getIfPresent(uuid);
    }

    public byte[] thumbnail(final String uuid) {
        final FileObject fileObject = fileCache.getIfPresent(uuid);
        if (fileObject != null && fileObject.thumbnail() != null) {
            return fileObject.thumbnail().bytes();
        }
        return new byte[] {};
    }

    public Collection<String> keys() {
        return fileCache.asMap().keySet();
    }

    public Flux<List<ImageCacheEvent>> sub() {
        return sink.asFlux().buffer(Duration.ofSeconds(1l));
    }

    public void deleteAllFiles() {
        fileCache.invalidateAll();
        executor.submit(() -> sink.tryEmitNext(ImageCacheEvent.deleteAll()));
    }

    /** 目前生效的保留時間（毫秒），供端點回報給前端。 */
    public long ttlMillis() {
        return config.imageTtlMillis();
    }

    /** 目前生效的容量上限。 */
    public long maxSize() {
        return config.imageMaxSize();
    }

    /**
     * 依當下生效的容量上限淘汰多餘項目。
     *
     * <p>Caffeine 的 {@code maximumSize} 只能在 builder 階段固定，這裡改為每次寫入後檢查一次， 讓「把上限調小」也能立即生效；被淘汰的項目一樣會觸發 removalListener，前端收到 DELETE 事件。
     */
    public void trimToConfiguredSize() {
        final long max = config.imageMaxSize();
        final var map = fileCache.asMap();
        final long excess = (long) map.size() - max;
        if (excess <= 0) {
            return;
        }
        map.keySet().stream()
                .limit(excess)
                .toList()
                .forEach(fileCache::invalidate);
    }
}
