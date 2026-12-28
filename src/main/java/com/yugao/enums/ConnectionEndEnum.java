package com.yugao.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.RequiredArgsConstructor;

import java.util.Locale;

/** 一条连接为什么断了。到期的，本人在网页上点一下就能接着用；别的要从那台电脑或那个程序重新连。 */
@RequiredArgsConstructor
public enum ConnectionEndEnum {
    /** 很久没用 */
    IDLE(true),
    /** 连上很久了 */
    AGE(true),
    /** 本人断开的，或者在那边退出了 */
    REVOKED(false),
    /** 旧的登录信息被人在别处拿来用 */
    REUSED(false),
    /** 改了密码 */
    PASSWORD(false),
    /** 账号停用了 */
    DISABLED(false);

    private final boolean renewable;

    public boolean renewable() {
        return renewable;
    }

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
