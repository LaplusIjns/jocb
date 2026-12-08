package com.github.laplusijns;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jspecify.annotations.NonNull;

/**
 * 暫存檔案物件。
 *
 * <p>檔案內容（{@code bytes}）僅存在 JVM 記憶體中，透過 {@code @JsonIgnore} 避免被 Hilla 序列化 到前端；前端只會拿到 metadata 與用來組出下載連結的 {@code id}。
 *
 * @param id 下載連結用的識別碼（UUID，避免檔名碰撞與洩漏原始名稱）
 * @param originalFilename 使用者上傳時的原始檔名，下載時用於 Content-Disposition
 * @param bytes 檔案內容，只在記憶體中，不落地
 * @param size 檔案大小（bytes）
 * @param contentType 上傳時回報的 MIME type，可能為 null（例如貼上或未知類型）
 * @param created 建立時間（epoch millis）
 * @param expired 到期時間（epoch millis），屆時由 {@link TempFileCache} 自動移除
 */
public record TempFileObject(
        @NonNull String id,
        @NonNull String originalFilename,
        @JsonIgnore byte[] bytes,
        long size,
        String contentType,
        long created,
        long expired) {}
