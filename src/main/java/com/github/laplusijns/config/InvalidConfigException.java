package com.github.laplusijns.config;

import org.jspecify.annotations.Nullable;

/**
 * 設定值不合法時拋出，會被 {@link ConfigEndpoint} 轉成 {@link ConfigResult} 回給前端顯示。
 *
 * <p>沿用 {@link IllegalArgumentException}，讓既有的校驗邏輯（例如 {@code Long.parseLong}） 可以直接往外丟而不必包一層。
 */
public class InvalidConfigException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final String key;

    public InvalidConfigException(final String key, final String message) {
        super(message);
        this.key = key;
    }

    public InvalidConfigException(
            final String key, final String message, final @Nullable Throwable cause) {
        super(message, cause);
        this.key = key;
    }

    /** 出問題的設定項目；批次校驗時用來告訴前端哪一列有錯。 */
    public String key() {
        return key;
    }
}
