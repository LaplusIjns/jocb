package com.github.laplusijns;

public enum EventType {
    ADD,
    DELETE,
    DELETE_ALL,
    /** 暫存到期（由 TTL 驅動的自動清除），使用者未主動刪除 */
    EXPIRE
}
