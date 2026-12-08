package com.github.laplusijns;

import com.github.laplusijns.config.RuntimeConfigService;
import java.nio.charset.StandardCharsets;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/blob")
public class BlobController {

    ImageCache imageCache;
    TempFileCache tempFileCache;
    RuntimeConfigService config;

    public BlobController(
            final ImageCache imageCache,
            final TempFileCache tempFileCache,
            final RuntimeConfigService config) {
        super();
        this.imageCache = imageCache;
        this.tempFileCache = tempFileCache;
        this.config = config;
    }

    /**
     * 圖片的 Cache-Control max-age（秒）。
     *
     * <p>每次請求都重新計算，讓設定頁面調整「圖片」策略後，回應標頭立即跟著改變。 存活時間短於 1 秒時視為不快取。
     */
    private String imageCacheControl() {
        final long seconds = config.imageTtlMillis() / 1000L;
        return seconds <= 0 ? "no-store" : "max-age=" + seconds + ", immutable";
    }

    @GetMapping("/{uuid}")
    public ResponseEntity<byte[]> downloadFile(@PathVariable final String uuid) {
        final FileObject file = imageCache.file(uuid);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        final ContentDisposition contentDisposition = ContentDisposition.builder("attachment")
                .filename(file.originalFilename(), StandardCharsets.UTF_8) // 自動處理非 ASCII 字元
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CACHE_CONTROL, imageCacheControl())
                .body(file.bytes());
    }

    @GetMapping("/thumbnail/{uuid}")
    public ResponseEntity<byte[]> downloadFile2(@PathVariable final String uuid) {
        final byte[] bs = imageCache.thumbnail(uuid);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CACHE_CONTROL, imageCacheControl())
                .body(bs);
    }

    /**
     * 暫存檔案下載。
     *
     * <p>兩種結果：
     *
     * <ul>
     *   <li>檔案仍在暫存中 → 200，附 Content-Disposition（attachment + filename*，支援非 ASCII 檔名），瀏覽器會直接下載並帶回正確檔名。
     *   <li>檔案已到期／已刪除／從未存在 → 410 Gone，附純文字說明；這是給直接貼上連結的人看到的結果。
     * </ul>
     *
     * <p>回應刻意不快取（{@code no-store}），避免檔案到期後瀏覽器或代理伺服器仍從快取送出內容。
     */
    @GetMapping("/temp/{id}")
    public ResponseEntity<byte[]> downloadTempFile(@PathVariable final String id) {
        final TempFileObject file = tempFileCache.get(id);
        if (file == null) {
            return ResponseEntity.status(HttpStatus.GONE)
                    .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
                    .cacheControl(CacheControl.noStore())
                    .body("This download link has expired or no longer exists.".getBytes(StandardCharsets.UTF_8));
        }

        final ContentDisposition contentDisposition = ContentDisposition.builder("attachment")
                .filename(file.originalFilename(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore())
                .body(file.bytes());
    }
}
