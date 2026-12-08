package com.github.laplusijns.config;

import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.hilla.Endpoint;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * 設定頁面（{@code /settings}）使用的端點。
 *
 * <p>所有變更都交給 {@link RuntimeConfigService}，套用後立即生效，不需要重啟或重新部署。
 *
 * <p>安全性提醒：此端點與專案其他端點一樣是 {@code @AnonymousAllowed}（本專案沒有登入機制）。 若要公開部署，請務必先為此端點加上驗證，否則任何人都能修改伺服器設定。
 */
@Endpoint
@AnonymousAllowed
public class ConfigEndpoint {

    private final RuntimeConfigService runtimeConfigService;

    public ConfigEndpoint(final RuntimeConfigService runtimeConfigService) {
        super();
        this.runtimeConfigService = runtimeConfigService;
    }

    /** 所有可調整的設定項目與目前生效值。 */
    @NonNull
    public List<@NonNull ConfigEntry> configs() {
        return runtimeConfigService.entries();
    }

    /**
     * 套用變更。
     *
     * @param changes 設定項目識別碼（{@link ConfigKey#key()}）→ 新值；未列出的項目維持不變
     */
    @NonNull
    public ConfigResult updateConfigs(@Nullable final Map<String, String> changes) {
        final Map<ConfigKey, String> parsed = new LinkedHashMap<>();
        final List<String> errors = new ArrayList<>();
        if (changes != null) {
            for (final Map.Entry<String, String> entry : changes.entrySet()) {
                final ConfigKey key = findKey(entry.getKey());
                if (key == null) {
                    errors.add("未知的設定項目：" + entry.getKey());
                } else {
                    parsed.put(key, entry.getValue());
                }
            }
        }
        if (!errors.isEmpty()) {
            return ConfigResult.fail(errors, runtimeConfigService.entries());
        }
        return runtimeConfigService.apply(parsed);
    }

    /** 把指定項目還原成啟動時設定檔的值。 */
    @NonNull
    public ConfigResult resetConfigs(@Nullable final List<String> keys) {
        final List<ConfigKey> parsed = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
        if (keys != null) {
            for (final String key : keys) {
                final ConfigKey found = findKey(key);
                if (found == null) {
                    errors.add("未知的設定項目：" + key);
                } else {
                    parsed.add(found);
                }
            }
        }
        if (!errors.isEmpty()) {
            return ConfigResult.fail(errors, runtimeConfigService.entries());
        }
        return runtimeConfigService.reset(parsed);
    }

    /** 執行期覆寫檔的位置；前端用來告訴使用者「修改會被寫到哪裡」。 */
    @NonNull
    public String overrideFile() {
        return runtimeConfigService.overrideFilePath();
    }

    /** 覆寫檔是否可寫；不可寫時仍可即時調整，但重啟後會回到設定檔的值。 */
    public boolean persistenceEnabled() {
        return runtimeConfigService.persistenceEnabled();
    }

    private static @Nullable ConfigKey findKey(final @Nullable String key) {
        if (key == null) {
            return null;
        }
        for (final ConfigKey candidate : ConfigKey.values()) {
            if (candidate.key().equals(key)) {
                return candidate;
            }
        }
        return null;
    }
}
