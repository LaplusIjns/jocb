package com.github.laplusijns;

import org.jspecify.annotations.NonNull;

/** 暫存檔案變更事件，透過 {@code subscribeTempFileUpdates} 推送給所有開啟頁面的使用者。 */
public record TempFileEvent(
        EventType type,
        @NonNull String id,
        String originalFilename,
        Long size,
        String contentType,
        Long created,
        Long expired) {

    public static TempFileEvent add(final TempFileObject f) {
        return new TempFileEvent(
                EventType.ADD, f.id(), f.originalFilename(), f.size(), f.contentType(), f.created(), f.expired());
    }

    public static TempFileEvent delete(final String id) {
        return new TempFileEvent(EventType.DELETE, id, null, null, null, null, null);
    }

    public static TempFileEvent expire(final String id) {
        return new TempFileEvent(EventType.EXPIRE, id, null, null, null, null, null);
    }

    public static TempFileEvent deleteAll() {
        return new TempFileEvent(EventType.DELETE_ALL, "", null, null, null, null, null);
    }
}
