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
    private Ocr ocr = new Ocr();
    private Boolean enableThumbnail = Boolean.FALSE;
    private Integer sizeThumbnail = 300;
    /** 單一上傳檔案大小上限（bytes），預設 10 MB；對齊 spring.servlet.multipart.max-file-size。 */
    private Long maxUploadSize = 10L * 1024 * 1024;
    /** 文字剪貼板單筆內容長度上限（字元）。 */
    private Integer maxTextLength = 100_000;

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

    public Integer getMaxTextLength() {
        return maxTextLength;
    }

    public void setMaxTextLength(final Integer maxTextLength) {
        this.maxTextLength = maxTextLength;
    }

    public Ocr getOcr() {
        return ocr;
    }

    public void setOcr(final Ocr ocr) {
        this.ocr = ocr;
    }

    /**
     * AI OCR 呼叫參數。
     *
     * <p>這些值會在建立 OpenAI client 時使用，因此只能影響之後建立的連線；在設定頁面調整後需重啟才會完全套用， 但仍可透過設定頁面檢視與預先修改。
     */
    public static class Ocr {
        /** 呼叫 LLM 的逾時秒數。 */
        private Integer timeoutSeconds = 60;
        /** 失敗重試次數。 */
        private Integer maxRetries = 2;

        public Integer getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(final Integer timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public Integer getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(final Integer maxRetries) {
            this.maxRetries = maxRetries;
        }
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
