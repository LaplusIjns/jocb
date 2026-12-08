package com.github.laplusijns;

import com.github.laplusijns.config.RuntimeConfigService;
import com.vaadin.flow.i18n.I18NProvider;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.hilla.Endpoint;
import com.vaadin.hilla.EndpointSubscription;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.web.multipart.MultipartFile;

@Endpoint
@AnonymousAllowed
public class EndpointService {

    ImageCache imageCache;
    TextCache textCache;
    I18NProvider i18nProvider;
    RuntimeConfigService config;
    private List<LocaleInfo> localeInfos;

    public EndpointService(
            final ImageCache imageCache,
            final TextCache textCache,
            final I18NProvider i18nProvider,
            final RuntimeConfigService config) {
        super();
        this.imageCache = imageCache;
        this.textCache = textCache;
        this.i18nProvider = i18nProvider;
        this.localeInfos = i18nProvider.getProvidedLocales().stream()
                .map(t -> new LocaleInfo(t.getDisplayLanguage(t), t.toString()))
                .toList();
        // 設定值不再於建構時快取：縮圖開關、尺寸與各 TTL 都改為「每次使用時」向 RuntimeConfigService 取當下生效值，
        // 這樣設定頁面調整後立即生效，不需要重啟。
        this.config = config;
    }

    @NonNull
    public String uploadFile(@NonNull final MultipartFile file) throws IOException {

        final String uuid = UUID.randomUUID().toString();
        final String contentType = file.getContentType();
        final byte[] fileBytes = file.getBytes();

        Integer width = null;
        Integer height = null;
        FileObject.Thumbnail thumbnail = null;

        final BufferedImage image = ImageIO.read(new ByteArrayInputStream(fileBytes));

        if (image != null) {
            width = image.getWidth();
            height = image.getHeight();
            if (config.enableThumbnail()) {
                thumbnail = createThumbnail(image);
            }
        }

        final long expired = System.currentTimeMillis() + config.imageTtlMillis();

        final FileObject fileObject = new FileObject(
                expired, file.getOriginalFilename(), fileBytes, uuid, width, height, contentType, thumbnail);

        imageCache.put(fileObject);

        return "%s_%d_%s".formatted(file.getOriginalFilename(), file.getSize(), uuid);
    }

    @NonNull
    public List<@NonNull LocaleInfo> locales() {
        return localeInfos;
    }

    @Nullable
    public FileObject downloadFile(final String uuid) {
        return imageCache.file(uuid);
    }

    @NonNull
    public Collection<@NonNull String> downloadFileStrs() {
        return imageCache.keys();
    }

    public void deleteFile(@NonNull final String uuid) {
        imageCache.delete(uuid);
    }

    public void deleteAllFiles() {
        imageCache.deleteAllFiles();
    }

    @NonNull
    public TextObject uploadText(@NonNull final String text) {
        // 長度上限每次讀取當下生效值；超過時丟出與暫存檔案相同的業務錯誤，前端可一致處理
        if (text.length() > config.maxTextLength()) {
            throw new TempFileException(TempFileError.TEXT_TOO_LARGE);
        }
        final long expired = System.currentTimeMillis() + config.textTtlMillis();
        final TextObject textObject = new TextObject(expired, text);
        textCache.put(textObject);
        return textObject;
    }

    public void deleteText(@NonNull final String text) {
        textCache.delete(text);
    }

    public void deleteAllTexts() {
        textCache.deleteAllTexts();
    }

    @NonNull
    public Collection<@NonNull TextObject> downloadTexts() {
        return textCache.keys();
    }

    @NonNull
    public String contextPath() {
        return VaadinService.getCurrentRequest().getContextPath();
    }

    @NonNull
    public EndpointSubscription<@NonNull List<@NonNull ImageCacheEvent>> subscribeImageUpdates() {
        return EndpointSubscription.of(imageCache.sub(), () -> {});
    }

    @NonNull
    public EndpointSubscription<@NonNull List<@NonNull TextCacheEvent>> subscribeTextUpdates() {
        return EndpointSubscription.of(textCache.sub(), () -> {});
    }

    private FileObject.Thumbnail createThumbnail(final BufferedImage original) throws IOException {
        // 尺寸每次重新讀取，設定頁面調整後下一張上傳的圖片立即套用新尺寸
        final int maxSize = config.sizeThumbnail();

        final int originalWidth = original.getWidth();
        final int originalHeight = original.getHeight();

        final float scale = Math.min((float) maxSize / originalWidth, (float) maxSize / originalHeight);

        final int thumbWidth = Math.round(originalWidth * scale);
        final int thumbHeight = Math.round(originalHeight * scale);

        final BufferedImage thumbnailImage = new BufferedImage(thumbWidth, thumbHeight, BufferedImage.TYPE_INT_RGB);

        final Graphics2D g2d = thumbnailImage.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2d.drawImage(original, 0, 0, thumbWidth, thumbHeight, null);
        g2d.dispose();

        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(thumbnailImage, "jpg", baos);

        return new FileObject.Thumbnail(thumbWidth, thumbHeight, baos.toByteArray());
    }
}
