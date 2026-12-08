package com.github.laplusijns.config;

import com.github.laplusijns.JocbProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 執行期設定（熱配置）的核心。
 *
 * <p>原本所有設定都在啟動時由 {@link JocbProperties} 讀進 immutable 的欄位，之後就固定不動。 這裡在它之上加一層「生效值」：
 *
 * <ul>
 *   <li>啟動時以 {@link JocbProperties}（＝設定檔／環境變數）作為初值。
 *   <li>{@link #apply(Map)} 校驗後即時更新生效值，並寫回 {@code jocb.hot-config.file} 指定的檔案。
 *   <li>所有使用端（各 Cache、Endpoint、Controller）改為「每次要用才呼叫 getter」，因此不必重啟、 也不必重新部署即可生效。
 * </ul>
 *
 * <p>執行期修改會寫進一個獨立的 properties 檔（預設 {@code config/runtime-config.properties}）， 下次啟動時自動覆蓋設定檔的值，避免「重啟後又變回去」。設定檔本身不會被改動。
 *
 * <p>另外會定期檢查該檔案的修改時間，若有人直接改檔案（或由其他節點寫入），也會自動載入， 形成「設定頁面 ↔ 檔案」雙向同步。
 */
@Service
public class RuntimeConfigService {

    private static final Logger LOG = LoggerFactory.getLogger(RuntimeConfigService.class);

    /** 時間單位的選項順序：由小到大，設定頁面下拉選單照這個順序顯示。 */
    private static final List<String> TIME_UNIT_OPTIONS =
            List.of("MILLISECONDS", "SECONDS", "MINUTES", "HOURS", "DAYS");

    /** 布林選項。 */
    private static final List<String> BOOLEAN_OPTIONS = List.of("true", "false");

    private final JocbProperties jocbProperties;
    private final Path overrideFile;
    private final boolean persistenceEnabled;
    private final String persistenceDisabledReason;

    /** 啟動時讀到的值（來自設定檔／環境變數），用於顯示「哪些項目被即時改過」。 */
    private final Map<ConfigKey, String> startupValues = new EnumMap<>(ConfigKey.class);

    /** 目前生效值。以不可變 Map 整體替換，讀取端不需要鎖。 */
    private volatile Map<ConfigKey, String> values;

    /** 最後一次讀到的檔案修改時間，用來判斷外部是否改過檔案。 */
    private volatile FileTime lastSeenFileTime;

    public RuntimeConfigService(
            final JocbProperties jocbProperties,
            @Value("${jocb.hot-config.file:config/runtime-config.properties}") final String overrideFilePath) {
        this.jocbProperties = jocbProperties;
        this.overrideFile = Path.of(overrideFilePath).toAbsolutePath().normalize();

        final Map<ConfigKey, String> fromProperties = snapshotOf(jocbProperties);
        startupValues.putAll(fromProperties);
        this.values = Map.copyOf(fromProperties);

        // 讀取上次的執行期覆寫值（若有），失敗不影響啟動，只記錄警告
        final FileState state = readOverrideFile();
        final Map<ConfigKey, String> merged = new EnumMap<>(fromProperties);
        state.stored().forEach((key, raw) -> {
            try {
                merged.put(key, normalize(key, raw));
            } catch (InvalidConfigException e) {
                LOG.warn("ignore invalid override value in {}: {}", overrideFile, e.getMessage());
            }
        });
        this.values = Map.copyOf(merged);
        this.lastSeenFileTime = state.lastModified();

        // 檔案不存在或無法寫入時，仍然可以在記憶體中熱調整，只是重啟後會回到設定檔的值
        final Path parent = overrideFile.getParent();
        String reason = null;
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            final Path probeDir = parent != null ? parent : Path.of(".").toAbsolutePath();
            if (!Files.isWritable(probeDir)) {
                reason = "目錄不可寫：" + probeDir;
            }
        } catch (IOException | RuntimeException e) {
            reason = e.getMessage();
        }
        this.persistenceEnabled = reason == null;
        this.persistenceDisabledReason = reason;

        if (!state.stored().isEmpty()) {
            LOG.info("loaded {} runtime override(s) from {}", state.stored().size(), overrideFile);
        }
        if (!persistenceEnabled) {
            LOG.warn(
                    "runtime config will not be persisted to {} ({}); changes still take effect until restart",
                    overrideFile,
                    persistenceDisabledReason);
        }
    }

    /* ==================== 給使用端讀取的強型別 getter ==================== */

    public long textTimeoutValue() {
        return longValue(ConfigKey.TEXT_TIMEOUT_VALUE);
    }

    public TimeUnit textTimeoutUnit() {
        return timeUnit(ConfigKey.TEXT_TIMEOUT_UNIT);
    }

    public long textMaxSize() {
        return longValue(ConfigKey.TEXT_TIMEOUT_MAX_SIZE);
    }

    public long imageTimeoutValue() {
        return longValue(ConfigKey.IMAGE_TIMEOUT_VALUE);
    }

    public TimeUnit imageTimeoutUnit() {
        return timeUnit(ConfigKey.IMAGE_TIMEOUT_UNIT);
    }

    public long imageMaxSize() {
        return longValue(ConfigKey.IMAGE_TIMEOUT_MAX_SIZE);
    }

    public long tempFileTimeoutValue() {
        return longValue(ConfigKey.TEMP_FILE_TIMEOUT_VALUE);
    }

    public TimeUnit tempFileTimeoutUnit() {
        return timeUnit(ConfigKey.TEMP_FILE_TIMEOUT_UNIT);
    }

    public long tempFileMaxSize() {
        return longValue(ConfigKey.TEMP_FILE_TIMEOUT_MAX_SIZE);
    }

    public boolean enableThumbnail() {
        return Boolean.parseBoolean(raw(ConfigKey.ENABLE_THUMBNAIL));
    }

    public int sizeThumbnail() {
        return Integer.parseInt(raw(ConfigKey.SIZE_THUMBNAIL));
    }

    /** 單一上傳檔案大小上限（bytes）。 */
    public long maxUploadSize() {
        return longValue(ConfigKey.MAX_UPLOAD_SIZE);
    }

    /** 文字剪貼板單筆內容長度上限（字元）。 */
    public int maxTextLength() {
        return Integer.parseInt(raw(ConfigKey.MAX_TEXT_LENGTH));
    }

    // OCR 逾時與重試次數刻意不提供 getter：它們只在啟動時建立 OpenAI client 時使用一次，
    // 由 JocbLLMConfig 直接讀 JocbProperties。設定頁面仍可透過 entries()/apply() 調整並持久化，
    // 但值要等重啟才會套用到已建立的 client。

    /** 各過期策略換算後的 TTL（毫秒），供前端顯示「目前保留多久」。 */
    public long textTtlMillis() {
        return textTimeoutUnit().toMillis(textTimeoutValue());
    }

    public long imageTtlMillis() {
        return imageTimeoutUnit().toMillis(imageTimeoutValue());
    }

    public long tempFileTtlMillis() {
        return tempFileTimeoutUnit().toMillis(tempFileTimeoutValue());
    }

    /* ==================== 設定頁面用：讀取與套用 ==================== */

    /** 目前生效值組成的不可變快照，可直接餵給 {@link #apply(Map)}。 */
    public Map<ConfigKey, String> snapshot() {
        return values;
    }

    /** 所有設定項目的現況，依 {@link ConfigKey} 宣告順序回傳。 */
    public List<ConfigEntry> entries() {
        final Map<ConfigKey, String> current = values;
        final List<ConfigEntry> result = new ArrayList<>(ConfigKey.values().length);
        for (final ConfigKey key : ConfigKey.values()) {
            result.add(new ConfigEntry(
                    key.key(),
                    key.propertyName(),
                    key.section(),
                    key.type(),
                    current.get(key),
                    startupValues.get(key),
                    key.min(),
                    key.max(),
                    optionsOf(key)));
        }
        return List.copyOf(result);
    }

    /**
     * 套用一批變更。
     *
     * <p>採「全部成功或全部不動」：只要有任何一個值不合法就整批拒絕，避免只套用一半造成設定互相矛盾。 校驗通過後才替換生效值並寫檔。
     *
     * @param changes 設定項目 → 新的字串值（未列出的項目維持不變）
     * @return 套用結果；失敗時 {@link ConfigResult#values()} 仍會附上目前的設定，方便前端還原畫面
     */
    public ConfigResult apply(final @Nullable Map<ConfigKey, String> changes) {
        if (changes == null || changes.isEmpty()) {
            return ConfigResult.ok(List.of(), entries());
        }

        final Map<ConfigKey, String> next = new EnumMap<>(values);
        final List<String> errors = new ArrayList<>();
        final List<String> changed = new ArrayList<>();

        for (final Map.Entry<ConfigKey, String> change : changes.entrySet()) {
            final ConfigKey key = change.getKey();
            try {
                final String normalized = normalize(key, change.getValue());
                if (!Objects.equals(next.get(key), normalized)) {
                    changed.add(key.key());
                }
                next.put(key, normalized);
            } catch (InvalidConfigException e) {
                errors.add(e.getMessage());
            }
        }

        if (!errors.isEmpty()) {
            return ConfigResult.fail(errors, entries());
        }

        if (changed.isEmpty()) {
            return ConfigResult.ok(List.of(), entries());
        }

        this.values = Map.copyOf(next);
        persist();
        LOG.info("runtime config updated: {}", changed);
        return ConfigResult.ok(changed, entries());
    }

    /** 把指定項目還原成啟動時設定檔的值。 */
    public ConfigResult reset(final List<ConfigKey> keys) {
        final Map<ConfigKey, String> changes = new LinkedHashMap<>();
        for (final ConfigKey key : keys) {
            changes.put(key, startupValues.get(key));
        }
        // 空清單時仍要走完 apply，讓呼叫端拿到一致的 ConfigResult（而不是被 apply 當成「沒有變更」而略過）
        if (changes.isEmpty()) {
            return ConfigResult.ok(List.of(), entries());
        }
        return apply(changes);
    }

    /** 執行期覆寫檔的絕對路徑（設定頁面顯示用）。 */
    public String overrideFilePath() {
        return overrideFile.toString();
    }

    /** 執行期覆寫檔是否可寫；不可寫時設定仍然即時生效，只是重啟後會回到設定檔的值。 */
    public boolean persistenceEnabled() {
        return persistenceEnabled;
    }

    public @Nullable String persistenceDisabledReason() {
        return persistenceDisabledReason;
    }

    /* ==================== 校驗與正規化 ==================== */

    /**
     * 把外部輸入（設定頁面字串、properties 檔內容、環境變數）正規化成可以安全儲存的字串。
     *
     * @throws InvalidConfigException 型別錯誤或超出允許範圍時
     */
    String normalize(final ConfigKey key, final @Nullable String raw) {
        final String text = raw == null ? "" : raw.strip();
        if (text.isEmpty()) {
            throw new InvalidConfigException(key.key(), label(key) + ": 不可為空");
        }
        return switch (key.type()) {
            case INTEGER, LONG -> normalizeNumber(key, text);
            case BOOLEAN -> normalizeBoolean(key, text);
            case TIME_UNIT -> normalizeTimeUnit(key, text);
        };
    }

    private static String normalizeNumber(final ConfigKey key, final String text) {
        final long value;
        try {
            value = Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new InvalidConfigException(key.key(), label(key) + ": 必須是整數（收到 " + text + "）", e);
        }
        final long min = Long.parseLong(key.min());
        final long max = Long.parseLong(key.max());
        if (value < min || value > max) {
            throw new InvalidConfigException(
                    key.key(), label(key) + ": 必須介於 " + min + " 與 " + max + " 之間（收到 " + value + "）");
        }
        if (key.type() == ConfigKey.ConfigValueType.INTEGER && value > Integer.MAX_VALUE) {
            throw new InvalidConfigException(key.key(), label(key) + ": 超出整數範圍");
        }
        return Long.toString(value);
    }

    private static String normalizeBoolean(final ConfigKey key, final String text) {
        if ("true".equalsIgnoreCase(text)) {
            return "true";
        }
        if ("false".equalsIgnoreCase(text)) {
            return "false";
        }
        throw new InvalidConfigException(key.key(), label(key) + ": 必須是 true 或 false（收到 " + text + "）");
    }

    private static String normalizeTimeUnit(final ConfigKey key, final String text) {
        final String upper = text.toUpperCase(Locale.ROOT);
        if (!TIME_UNIT_OPTIONS.contains(upper)) {
            throw new InvalidConfigException(
                    key.key(), label(key) + ": 不支援的時間單位 " + text + "，可用值為 " + TIME_UNIT_OPTIONS);
        }
        return upper;
    }

    /* ==================== 檔案持久化與外部變更偵測 ==================== */

    /**
     * 定期檢查覆寫檔是否有外部變更（例如手動編輯、其他節點寫入），有就重新載入。
     *
     * <p>只在檔案內容真的不同時才替換生效值，避免無謂的 log 與震動。
     */
    @Scheduled(fixedDelay = 5_000L, initialDelay = 5_000L)
    public void reloadIfFileChanged() {
        if (!persistenceEnabled || !Files.exists(overrideFile)) {
            return;
        }
        try {
            final FileTime modified = Files.getLastModifiedTime(overrideFile);
            final FileTime seen = lastSeenFileTime;
            if (seen != null && modified.equals(seen)) {
                return;
            }
            final FileState state = readOverrideFile();
            final Map<ConfigKey, String> next = new EnumMap<>(startupValues);
            state.stored().forEach((key, raw) -> {
                try {
                    next.put(key, normalize(key, raw));
                } catch (InvalidConfigException e) {
                    LOG.warn("ignore invalid override value in {}: {}", overrideFile, e.getMessage());
                }
            });
            this.lastSeenFileTime = state.lastModified();
            if (!next.equals(values)) {
                this.values = Map.copyOf(next);
                LOG.info("runtime config reloaded from {}", overrideFile);
            }
        } catch (IOException e) {
            LOG.debug("check runtime config file failed: {}", e.getMessage());
        }
    }

    private void persist() {
        if (!persistenceEnabled) {
            return;
        }
        final Map<ConfigKey, String> current = values;
        final Properties properties = new Properties();
        // 只寫「與啟動值不同」的項目：還原成預設值後就從檔案移除，下次啟動自然回到設定檔的值
        for (final ConfigKey key : ConfigKey.values()) {
            final String value = current.get(key);
            if (!Objects.equals(value, startupValues.get(key))) {
                properties.setProperty(key.propertyName(), value);
            }
        }
        try {
            final Path parent = overrideFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            // 先寫暫存檔再原子搬移，避免寫到一半被讀到半套設定
            final Path temp = Files.createTempFile(parent, "runtime-config", ".tmp");
            try (OutputStream out = Files.newOutputStream(temp)) {
                properties.store(out, "jocb runtime config overrides (managed by Settings page, hot reload)");
            }
            try {
                Files.move(temp, overrideFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicMoveFailed) {
                Files.move(temp, overrideFile, StandardCopyOption.REPLACE_EXISTING);
            }
            this.lastSeenFileTime = Files.getLastModifiedTime(overrideFile);
        } catch (IOException e) {
            LOG.error("failed to persist runtime config to {}: {}", overrideFile, e.getMessage());
        }
    }

    private FileState readOverrideFile() {
        if (!Files.exists(overrideFile)) {
            return new FileState(Map.of(), null);
        }
        final Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(overrideFile)) {
            properties.load(in);
        } catch (IOException | IllegalArgumentException e) {
            LOG.warn("failed to read runtime config {}: {}", overrideFile, e.getMessage());
            return new FileState(Map.of(), null);
        }

        final Map<ConfigKey, String> stored = new EnumMap<>(ConfigKey.class);
        for (final ConfigKey key : ConfigKey.values()) {
            final String raw = properties.getProperty(key.propertyName());
            if (raw != null && !raw.isBlank()) {
                stored.put(key, raw);
            }
        }
        FileTime modified = null;
        try {
            modified = Files.getLastModifiedTime(overrideFile);
        } catch (IOException e) {
            LOG.debug("read last modified time failed: {}", e.getMessage());
        }
        return new FileState(Map.copyOf(stored), modified);
    }

    /* ==================== 內部工具 ==================== */

    private String raw(final ConfigKey key) {
        return values.get(key);
    }

    private long longValue(final ConfigKey key) {
        return Long.parseLong(raw(key));
    }

    private TimeUnit timeUnit(final ConfigKey key) {
        return TimeUnit.valueOf(raw(key));
    }

    /** 啟動值一律取自 {@link JocbProperties}，維持與既有設定檔／環境變數完全相同的語意。 */
    private static Map<ConfigKey, String> snapshotOf(final JocbProperties properties) {
        final Map<ConfigKey, String> map = new EnumMap<>(ConfigKey.class);
        final JocbProperties.TimeoutBase text = properties.getTextTimeout();
        final JocbProperties.TimeoutBase image = properties.getImageTimeout();
        final JocbProperties.TimeoutBase tempFile = properties.getTempFileTimeout();

        map.put(ConfigKey.TEXT_TIMEOUT_VALUE, Long.toString(text.getValue()));
        map.put(ConfigKey.TEXT_TIMEOUT_UNIT, text.getUnit().name());
        map.put(ConfigKey.TEXT_TIMEOUT_MAX_SIZE, Long.toString(text.getMaxSize()));
        map.put(ConfigKey.IMAGE_TIMEOUT_VALUE, Long.toString(image.getValue()));
        map.put(ConfigKey.IMAGE_TIMEOUT_UNIT, image.getUnit().name());
        map.put(ConfigKey.IMAGE_TIMEOUT_MAX_SIZE, Long.toString(image.getMaxSize()));
        map.put(ConfigKey.TEMP_FILE_TIMEOUT_VALUE, Long.toString(tempFile.getValue()));
        map.put(ConfigKey.TEMP_FILE_TIMEOUT_UNIT, tempFile.getUnit().name());
        map.put(ConfigKey.TEMP_FILE_TIMEOUT_MAX_SIZE, Long.toString(tempFile.getMaxSize()));
        // Boolean 欄位在極端情況下可能被設成 null，這裡一律當作 false 處理
        map.put(ConfigKey.ENABLE_THUMBNAIL, Boolean.toString(Boolean.TRUE.equals(properties.getEnableThumbnail())));
        map.put(ConfigKey.SIZE_THUMBNAIL, Integer.toString(properties.getSizeThumbnail()));
        map.put(ConfigKey.MAX_UPLOAD_SIZE, Long.toString(properties.getMaxUploadSize()));
        map.put(ConfigKey.MAX_TEXT_LENGTH, Integer.toString(properties.getMaxTextLength()));
        map.put(ConfigKey.OCR_TIMEOUT_SECONDS, Integer.toString(properties.getOcr().getTimeoutSeconds()));
        map.put(ConfigKey.OCR_MAX_RETRIES, Integer.toString(properties.getOcr().getMaxRetries()));
        return map;
    }

    private static List<String> optionsOf(final ConfigKey key) {
        return switch (key.type()) {
            case BOOLEAN -> BOOLEAN_OPTIONS;
            case TIME_UNIT -> TIME_UNIT_OPTIONS;
            case INTEGER, LONG -> List.of();
        };
    }

    /** 錯誤訊息用的易讀名稱；i18n 文案在前端，後端保留中文訊息方便看 log 與 API 回應。 */
    private static String label(final ConfigKey key) {
        return key.propertyName();
    }

    /** 覆寫檔的讀取結果。 */
    private record FileState(Map<ConfigKey, String> stored, @Nullable FileTime lastModified) {}

    /** 供測試與診斷：目前生效值與啟動值的差異摘要。 */
    public String describe() {
        final Instant now = Instant.now();
        return "RuntimeConfigService{file=%s, overrides=%s, at=%s}"
                .formatted(overrideFile, entries().stream().filter(ConfigEntry::modified).map(ConfigEntry::key).toList(), now);
    }
}
