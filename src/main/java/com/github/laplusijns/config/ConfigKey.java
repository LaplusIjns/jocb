package com.github.laplusijns.config;

/**
 * 可由設定頁面即時調整的設定項目。
 *
 * <p>每個項目都對應 {@link RuntimeConfigService} 裡的一把「生效值」：設定頁面送出變更後， 生效值立刻被更新，所有執行中的元件（各過期策略、上傳流程、縮圖產生）都改為「每次使用時才讀取」， 因此不需要重啟或重新部署。
 *
 * <p>此 enum 同時是後端校驗、前端動態表單與 i18n 文案的單一來源：
 *
 * <ul>
 *   <li>{@code key} 與 {@code application.properties} 的屬性路徑一致（去掉 {@code jocb.} 前綴）， 方便對照設定檔。
 *   <li>{@code section} 用於設定頁面分組（每個過期策略一組）。
 *   <li>{@code type} 決定前端要顯示哪種輸入元件與後端如何解析／校驗。
 * </ul>
 */
public enum ConfigKey {
    /** 文字剪貼板：存活時間數值。 */
    TEXT_TIMEOUT_VALUE("text-timeout.value", Section.TEXT, ConfigValueType.LONG, "1", "525600", null),
    /** 文字剪貼板：存活時間單位。 */
    TEXT_TIMEOUT_UNIT("text-timeout.unit", Section.TEXT, ConfigValueType.TIME_UNIT, null, null, null),
    /** 文字剪貼板：最多保留筆數。 */
    TEXT_TIMEOUT_MAX_SIZE("text-timeout.max-size", Section.TEXT, ConfigValueType.LONG, "1", "1000000", null),
    /** 圖片：存活時間數值。 */
    IMAGE_TIMEOUT_VALUE("image-timeout.value", Section.IMAGE, ConfigValueType.LONG, "1", "525600", null),
    /** 圖片：存活時間單位。 */
    IMAGE_TIMEOUT_UNIT("image-timeout.unit", Section.IMAGE, ConfigValueType.TIME_UNIT, null, null, null),
    /** 圖片：最多保留張數。 */
    IMAGE_TIMEOUT_MAX_SIZE("image-timeout.max-size", Section.IMAGE, ConfigValueType.LONG, "1", "1000000", null),
    /** 暫存檔案：存活時間數值。 */
    TEMP_FILE_TIMEOUT_VALUE("temp-file-timeout.value", Section.TEMP_FILE, ConfigValueType.LONG, "1", "525600", null),
    /** 暫存檔案：存活時間單位。 */
    TEMP_FILE_TIMEOUT_UNIT("temp-file-timeout.unit", Section.TEMP_FILE, ConfigValueType.TIME_UNIT, null, null, null),
    /** 暫存檔案：同時保留的最大檔案數。 */
    TEMP_FILE_TIMEOUT_MAX_SIZE("temp-file-timeout.max-size", Section.TEMP_FILE, ConfigValueType.LONG, "1", "1000000", null),
    /** 上傳圖片時是否產生縮圖。 */
    ENABLE_THUMBNAIL("enable-thumbnail", Section.THUMBNAIL, ConfigValueType.BOOLEAN, null, null, null),
    /** 縮圖長邊上限（像素）。 */
    SIZE_THUMBNAIL("size-thumbnail", Section.THUMBNAIL, ConfigValueType.INTEGER, "16", "4096", null),
    /** 單一上傳檔案大小上限（bytes）。 */
    MAX_UPLOAD_SIZE(
            "max-upload-size",
            Section.UPLOAD,
            ConfigValueType.LONG,
            "1024",
            "1073741824",
            "1048576"),
    /** 文字剪貼板單筆內容長度上限（字元）。 */
    MAX_TEXT_LENGTH("max-text-length", Section.TEXT, ConfigValueType.INTEGER, "1", "1048576", null),
    /** AI OCR 逾時秒數；設定頁面可調整，但只套用於之後建立的連線（無法完全熱替換，故歸在「AI OCR」分組）。 */
    OCR_TIMEOUT_SECONDS("ocr.timeout-seconds", Section.OCR, ConfigValueType.INTEGER, "1", "3600", null),
    /** AI OCR 失敗重試次數。 */
    OCR_MAX_RETRIES("ocr.max-retries", Section.OCR, ConfigValueType.INTEGER, "0", "10", null);

    /** 設定頁面的分組；每個過期策略各自一組，方便使用者「一項策略一張卡片」地調整。 */
    public enum Section {
        TEXT,
        IMAGE,
        TEMP_FILE,
        THUMBNAIL,
        /** 上傳大小限制（圖片與暫存檔案共用）。 */
        UPLOAD,
        /** AI OCR 呼叫參數（僅供檢視／調整，不支援完整熱替換）。 */
        OCR
    }

    /** 值型別：決定前端輸入元件、後端解析方式與校驗規則。 */
    public enum ConfigValueType {
        /** 整數。 */
        INTEGER,
        /** 長整數（存活時間、容量上限都用這個，避免前端 JS number 精度問題）。 */
        LONG,
        /** 布林（true / false）。 */
        BOOLEAN,
        /** {@link java.util.concurrent.TimeUnit} 的列舉名稱，例如 {@code MINUTES}。 */
        TIME_UNIT
    }

    private final String key;
    private final Section section;
    private final ConfigValueType type;
    private final String min;
    private final String max;
    private final String step;

    ConfigKey(
            final String key,
            final Section section,
            final ConfigValueType type,
            final String min,
            final String max,
            final String step) {
        this.key = key;
        this.section = section;
        this.type = type;
        this.min = min;
        this.max = max;
        this.step = step;
    }

    /** 設定檔中的屬性路徑（不含 {@code jocb.} 前綴），例如 {@code text-timeout.value}。 */
    public String key() {
        return key;
    }

    /** 設定檔中的完整屬性名稱，例如 {@code jocb.text-timeout.value}。 */
    public String propertyName() {
        return "jocb." + key;
    }

    public Section section() {
        return section;
    }

    public ConfigValueType type() {
        return type;
    }

    public String min() {
        return min;
    }

    public String max() {
        return max;
    }

    public String step() {
        return step;
    }
}
