package com.github.laplusijns;

/**
 * 暫存檔案上傳的業務錯誤種類。
 *
 * <p>{@link TempFileException#getMessage()} 會是這裡的 {@code name()}，前端依此轉成對應語系的提示， 不依賴後端語系設定。
 */
public enum TempFileError {
    /** 上傳內容為空（0 bytes 或沒有選到檔案） */
    EMPTY_FILE,
    /** 檔案超過伺服器允許的大小（spring.servlet.multipart.max-file-size） */
    FILE_TOO_LARGE
}
