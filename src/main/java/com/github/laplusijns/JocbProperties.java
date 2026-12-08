package com.github.laplusijns;

import java.util.concurrent.TimeUnit;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "jocb")
public class JocbProperties {

    private TextTimeout textTimeout = new TextTimeout();
    private ImageTimeout imageTimeout = new ImageTimeout();
    private TempFileTimeout tempFileTimeout = new TempFileTimeout();
    private Boolean enableThumbnail = Boolean.FALSE;
    private Integer sizeThumbnail = 300;
    /** 單一上傳檔案大小上限（bytes），預設 512 MB；對齊 spring.servlet.multipart.max-file-size。 */
    private Long maxUploadSize = 512L * 1024 * 1024;

    public TextTimeout getTextTimeout() {
        return textTimeout;
    }

    public void setTextTimeout(final TextTimeout textTimeout) {
        this.textTimeout = textTimeout;
    }

    public ImageTimeout getImageTimeout() {
        return imageTimeout;
    }

    public void setImageTimeout(final ImageTimeout imageTimeout) {
        this.imageTimeout = imageTimeout;
    }

    public TempFileTimeout getTempFileTimeout() {
        return tempFileTimeout;
    }

    public void setTempFileTimeout(final TempFileTimeout tempFileTimeout) {
        this.tempFileTimeout = tempFileTimeout;
    }

    public Boolean getEnableThumbnail() {
        return enableThumbnail;
    }

    public void setEnableThumbnail(final Boolean enableThumbnail) {
        this.enableThumbnail = enableThumbnail;
    }

    public Integer getSizeThumbnail() {
        return sizeThumbnail;
    }

    public void setSizeThumbnail(final Integer sizeThumbnail) {
        this.sizeThumbnail = sizeThumbnail;
    }

    public Long getMaxUploadSize() {
        return maxUploadSize;
    }

    public void setMaxUploadSize(final Long maxUploadSize) {
        this.maxUploadSize = maxUploadSize;
    }

    public static class TimeoutBase {
        private long value = 20;
        private long maxSize = 128;
        private TimeUnit unit = TimeUnit.MINUTES;

        public long getValue() {
            return value;
        }

        public void setValue(final long value) {
            this.value = value;
        }

        public long getMaxSize() {
            return maxSize;
        }

        public void setMaxSize(final long maxSize) {
            this.maxSize = maxSize;
        }

        public TimeUnit getUnit() {
            return unit;
        }

        public void setUnit(final TimeUnit unit) {
            this.unit = unit;
        }
    }

    public static class TextTimeout extends TimeoutBase {}

    public static class ImageTimeout extends TimeoutBase {}

    /** 暫存檔案存活時間，預設 20 分鐘、最多 128 個檔案，可透過環境變數覆寫。 */
    public static class TempFileTimeout extends TimeoutBase {}
}
