package com.yugao.enums;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** 一次连接的请求走到了哪一步。 */
public enum ConnectRequestEnum {
    WAITING, APPROVED, DENIED, USED;

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
