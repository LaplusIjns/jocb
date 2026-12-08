package com.github.laplusijns.config;

import java.util.List;

/**
 * 設定頁面「儲存」的結果。
 *
 * @param success 是否全部套用成功
 * @param changed 實際被改變的設定項目
 * @param errors 被拒絕的項目與原因（每個元素形如 {@code jocb.text-timeout.value: 必須是整數}）
 * @param values 套用後（成功時）或維持現況（失敗時）的完整設定，前端可直接拿來更新畫面
 */
public record ConfigResult(boolean success, List<String> changed, List<String> errors, List<ConfigEntry> values) {

    public static ConfigResult ok(final List<String> changed, final List<ConfigEntry> values) {
        return new ConfigResult(true, List.copyOf(changed), List.of(), values);
    }

    public static ConfigResult fail(final List<String> errors, final List<ConfigEntry> values) {
        return new ConfigResult(false, List.of(), List.copyOf(errors), values);
    }
}
