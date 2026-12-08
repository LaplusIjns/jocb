package com.github.laplusijns;

import com.github.laplusijns.config.RuntimeConfigService;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.hilla.Endpoint;
import com.vaadin.hilla.EndpointSubscription;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

/**
 * 暫存檔案端點。
 *
 * <p>上傳的檔案不會寫入硬碟或資料庫，只放在 {@link TempFileCache}（記憶體 Cache）中；回傳的 {@link TempFileObject} 帶有 {@code id} 與 {@code expired}，前端據此組出可分享的下載連結：
 * {@code {origin}{contextPath}/blob/temp/{id}}。
 */
@Endpoint
@AnonymousAllowed
public class TempFileEndpoint {

    private static final Logger LOG = LoggerFactory.getLogger(TempFileEndpoint.class);

    private final TempFileCache tempFileCache;
    private final RuntimeConfigService config;

    public TempFileEndpoint(final TempFileCache tempFileCache, final RuntimeConfigService config) {
        super();
        this.tempFileCache = tempFileCache;
        this.config = config;
    }

    /**
     * 上傳檔案並暫存。
     *
     * @param file 使用者選取／貼上的檔案
     * @return 暫存檔案的 metadata（不含內容）
     * @throws IOException 讀取上傳內容失敗時
     * @throws TempFileException 檔案為空或超過大小限制時
     */
    @NonNull
    public TempFileObject uploadTempFile(@NonNull final MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize() <= 0) {
            throw new TempFileException(TempFileError.EMPTY_FILE);
        }
        // 大小上限每次上傳時讀取當下生效值；設定頁面調大後立即生效
        if (file.getSize() > config.maxUploadSize()) {
            throw new TempFileException(TempFileError.FILE_TOO_LARGE);
        }

        final byte[] bytes = file.getBytes();
        final long now = System.currentTimeMillis();
        final String id = UUID.randomUUID().toString();
        final String filename = sanitizeFilename(file.getOriginalFilename());
        // 每次上傳都取「當下生效」的 TTL，設定頁面調整後立即套用（不需重啟）
        final long ttlMillis = tempFileCache.ttlMillis();

        final TempFileObject fileObject = new TempFileObject(
                id, filename, bytes, bytes.length, file.getContentType(), now, now + ttlMillis);

        tempFileCache.put(id, fileObject);
        LOG.debug("temp file uploaded: id={}, name={}, size={}", id, filename, bytes.length);
        return fileObject;
    }

    /** 目前仍在暫存中（未到期）的檔案清單。 */
    @NonNull
    public Collection<@NonNull TempFileObject> tempFiles() {
        return tempFileCache.all();
    }

    /** 手動刪除暫存檔案；回傳是否確實刪除。 */
    public boolean deleteTempFile(@NonNull final String id) {
        return tempFileCache.delete(id);
    }

    public void deleteAllTempFiles() {
        tempFileCache.deleteAll();
    }

    /** 暫存檔案的存活時間（秒），前端用來顯示「上傳後可保留多久」的說明。 */
    @NonNull
    public Long tempFileTtlSeconds() {
        return tempFileCache.ttlMillis() / 1000L;
    }

    /** 目前生效的單一檔案大小上限（bytes），前端用來在選檔前先做友善提示。 */
    @NonNull
    public Long maxFileSizeBytes() {
        return config.maxUploadSize();
    }

    @NonNull
    public EndpointSubscription<@NonNull List<@NonNull TempFileEvent>> subscribeTempFileUpdates() {
        return EndpointSubscription.of(tempFileCache.sub(), () -> {});
    }

    /** 目前 request 的 context path（部署於子路徑時，用於組出正確的下載連結）。 */
    @NonNull
    public String contextPath() {
        return VaadinService.getCurrentRequest().getContextPath();
    }

    /** 去除路徑成分，避免原始檔名含有 {@code ../} 之類內容被寫進 Content-Disposition 或顯示於頁面。 */
    private static String sanitizeFilename(final @Nullable String original) {
        if (original == null || original.isBlank()) {
            return "download";
        }
        final String normalized = original.replace('\\', '/');
        final String base = normalized.substring(normalized.lastIndexOf('/') + 1);
        final String trimmed = base.strip();
        if (trimmed.isBlank() || ".".equals(trimmed) || "..".equals(trimmed)) {
            return "download";
        }
        // 也去掉會讓瀏覽器誤判的引號、換行與 NUL
        return trimmed.replaceAll("[\\r\\n\"\\u0000]", "_");
    }
}
