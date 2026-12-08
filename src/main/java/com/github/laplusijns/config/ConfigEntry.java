package com.github.laplusijns.config;

import java.util.List;

/**
 * 單一設定項目的現況，回傳給設定頁面顯示。
 *
 * @param key 設定項目的識別碼（{@link ConfigKey#key()}）
 * @param propertyName 對應的設定檔屬性名稱，方便使用者對照 {@code application.properties}
 * @param section 所屬分組（每個過期策略一組）
 * @param type 值型別
 * @param value 目前生效值（一律以字串傳遞，避免 JS number 精度問題）
 * @param startupValue 啟動時由設定檔／環境變數讀到的值；與 {@code value} 不同代表已被即時修改
 * @param min 允許的最小值（數字型別才有）
 * @param max 允許的最大值（數字型別才有）
 * @param options 可選值（布林與時間單位才有），供前端顯示下拉選單
 */
public record ConfigEntry(
        String key,
        String propertyName,
        ConfigKey.Section section,
        ConfigKey.ConfigValueType type,
        String value,
        String startupValue,
        String min,
        String max,
        List<String> options) {

    /** 是否已被執行期修改（尚未套用到設定檔）。 */
    public boolean modified() {
        return !java.util.Objects.equals(value, startupValue);
    }
}
