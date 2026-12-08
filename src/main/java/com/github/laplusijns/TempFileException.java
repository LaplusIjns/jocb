package com.github.laplusijns;

import org.jspecify.annotations.NonNull;

/**
 * 暫存檔案相關的業務錯誤。
 *
 * <p>訊息固定使用 {@link TempFileError} 的常數名稱（例如 {@code FILE_TOO_LARGE}）， 讓前端可以穩定比對後再轉成使用者當下語系的文案。
 */
public class TempFileException extends RuntimeException {

    private final TempFileError error;

    public TempFileException(final @NonNull TempFileError error) {
        super(error.name());
        this.error = error;
    }

    public TempFileError getError() {
        return error;
    }
}
