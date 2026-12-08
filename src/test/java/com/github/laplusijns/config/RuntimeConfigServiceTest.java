package com.github.laplusijns.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.laplusijns.JocbProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link RuntimeConfigService} 的校驗、即時生效與持久化行為測試。 */
class RuntimeConfigServiceTest {

    @TempDir
    Path tempDir;

    private Path file() {
        return tempDir.resolve("nested/runtime-config.properties");
    }

    private RuntimeConfigService service() {
        return new RuntimeConfigService(new JocbProperties(), file().toString());
    }

    @Test
    void startupValuesComeFromJocbProperties() {
        final JocbProperties properties = new JocbProperties();
        properties.getTextTimeout().setValue(5);
        properties.getTextTimeout().setUnit(TimeUnit.HOURS);
        properties.getTextTimeout().setMaxSize(10);
        final RuntimeConfigService service =
                new RuntimeConfigService(properties, file().toString());

        assertThat(service.textTimeoutValue()).isEqualTo(5);
        assertThat(service.textTimeoutUnit()).isEqualTo(TimeUnit.HOURS);
        assertThat(service.textMaxSize()).isEqualTo(10);
        assertThat(service.textTtlMillis()).isEqualTo(TimeUnit.HOURS.toMillis(5));
        // 啟動時沒有任何項目被視為「已修改」
        assertThat(service.entries()).noneMatch(ConfigEntry::modified);
    }

    @Test
    void applyUpdatesEffectiveValuesImmediately() {
        final RuntimeConfigService service = service();

        final ConfigResult result = service.apply(
                Map.of(ConfigKey.IMAGE_TIMEOUT_VALUE, "3", ConfigKey.IMAGE_TIMEOUT_UNIT, "DAYS"));

        assertThat(result.success()).isTrue();
        assertThat(result.changed()).containsExactlyInAnyOrder("image-timeout.value", "image-timeout.unit");
        assertThat(service.imageTimeoutValue()).isEqualTo(3);
        assertThat(service.imageTimeoutUnit()).isEqualTo(TimeUnit.DAYS);
        assertThat(service.imageTtlMillis()).isEqualTo(TimeUnit.DAYS.toMillis(3));
        // 其他策略不受影響
        assertThat(service.textTtlMillis()).isEqualTo(TimeUnit.MINUTES.toMillis(20));
    }

    @Test
    void invalidValueRejectsWholeBatch() {
        final RuntimeConfigService service = service();
        final long before = service.textTtlMillis();

        final ConfigResult result = service.apply(Map.of(
                ConfigKey.TEXT_TIMEOUT_VALUE, "0", // 低於下限 1
                ConfigKey.TEXT_TIMEOUT_UNIT, "HOURS"));

        assertThat(result.success()).isFalse();
        assertThat(result.errors()).singleElement().asString().contains("text-timeout.value");
        // 整批拒絕：合法的 unit 也不應該被套用
        assertThat(service.textTimeoutUnit()).isEqualTo(TimeUnit.MINUTES);
        assertThat(service.textTtlMillis()).isEqualTo(before);
    }

    @Test
    void nonNumericValueIsRejected() {
        final RuntimeConfigService service = service();

        final ConfigResult result = service.apply(Map.of(ConfigKey.SIZE_THUMBNAIL, "abc"));

        assertThat(result.success()).isFalse();
        assertThat(result.errors()).singleElement().asString().contains("必須是整數");
        assertThat(service.sizeThumbnail()).isEqualTo(300);
    }

    @Test
    void booleanAndEnumAreNormalized() {
        final RuntimeConfigService service = service();

        assertThat(service.apply(Map.of(ConfigKey.ENABLE_THUMBNAIL, "TRUE")).success())
                .isTrue();
        assertThat(service.enableThumbnail()).isTrue();

        assertThat(service.apply(Map.of(ConfigKey.ENABLE_THUMBNAIL, "no")).success())
                .isFalse();

        assertThat(service.apply(Map.of(ConfigKey.TEMP_FILE_TIMEOUT_UNIT, "hours")).success())
                .isTrue();
        assertThat(service.tempFileTimeoutUnit()).isEqualTo(TimeUnit.HOURS);
    }

    @Test
    void overridesArePersistedAndReloadedOnRestart() throws Exception {
        final RuntimeConfigService first = service();
        first.apply(Map.of(ConfigKey.TEMP_FILE_TIMEOUT_VALUE, "2", ConfigKey.TEMP_FILE_TIMEOUT_UNIT, "HOURS"));

        assertThat(Files.exists(file())).isTrue();
        assertThat(Files.readString(file())).contains("jocb.temp-file-timeout.value=2");

        // 模擬重啟：新的實例應該讀到上次的執行期覆寫值，而不是設定檔預設的 20 分鐘
        final RuntimeConfigService restarted = service();
        assertThat(restarted.tempFileTtlMillis()).isEqualTo(TimeUnit.HOURS.toMillis(2));
        assertThat(restarted.entries().stream().filter(ConfigEntry::modified).map(ConfigEntry::key))
                .containsExactlyInAnyOrder("temp-file-timeout.value", "temp-file-timeout.unit");
    }

    @Test
    void resetRestoresStartupValueAndDropsOverride() throws Exception {
        final RuntimeConfigService service = service();
        service.apply(Map.of(ConfigKey.SIZE_THUMBNAIL, "512"));
        assertThat(service.sizeThumbnail()).isEqualTo(512);

        final ConfigResult result = service.reset(List.of(ConfigKey.SIZE_THUMBNAIL));

        assertThat(result.success()).isTrue();
        assertThat(service.sizeThumbnail()).isEqualTo(300);
        // 還原成預設值後，覆寫檔就不再保留該項目
        assertThat(Files.readString(file())).doesNotContain("jocb.size-thumbnail");
    }

    @Test
    void externalFileChangeIsPickedUpByReload() throws Exception {
        final RuntimeConfigService service = service();
        service.apply(Map.of(ConfigKey.SIZE_THUMBNAIL, "512"));

        // 模擬有人直接改覆寫檔（或由其他節點寫入）
        Files.writeString(
                file(),
                """
                jocb.size-thumbnail=128
                jocb.text-timeout.value=7
                """);

        service.reloadIfFileChanged();

        assertThat(service.sizeThumbnail()).isEqualTo(128);
        assertThat(service.textTimeoutValue()).isEqualTo(7);
    }

    @Test
    void invalidOverrideFileEntriesAreIgnored() throws Exception {
        Files.createDirectories(file().getParent());
        Files.writeString(
                file(),
                """
                jocb.text-timeout.value=not-a-number
                jocb.image-timeout.value=9
                """);

        final RuntimeConfigService service = service();

        // 壞掉的那一項忽略（回到設定檔值），其餘正常套用
        assertThat(service.textTimeoutValue()).isEqualTo(20);
        assertThat(service.imageTimeoutValue()).isEqualTo(9);
    }
}
