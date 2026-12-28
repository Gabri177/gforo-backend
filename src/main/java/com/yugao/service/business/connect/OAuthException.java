package com.yugao.service.business.connect;

import com.yugao.enums.ConnectionEndEnum;
import lombok.Getter;

/** 授权这一块的错误，代号是标准里定的。description 给写程序的人和 agent 看，要说清楚接下来怎么办。 */
@Getter
public class OAuthException extends RuntimeException {

    private final String error;
    private final ConnectionEndEnum reason;

    public OAuthException(String error, String description) {
        this(error, description, null);
    }

    public OAuthException(String error, String description, ConnectionEndEnum reason) {
        super(description, null, false, false);
        this.error = error;
        this.reason = reason;
    }
}
