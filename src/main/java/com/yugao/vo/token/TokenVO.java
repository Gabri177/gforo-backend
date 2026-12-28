package com.yugao.vo.token;

import com.yugao.enums.TokenActionEnum;
import com.yugao.enums.TokenScopeEnum;

import java.util.Date;
import java.util.List;

/** 给主人看的令牌。原文不在里面，后端也没有。 */
public record TokenVO(Long id, String name, String hint, List<TokenScopeEnum> scopes, Date createTime, Date expireTime, boolean expired,
                      Date lastUsedTime, String lastUsedIp, List<Did> recent) {

    /** 替主人做过的一件事 */
    public record Did(TokenActionEnum action, Long targetId, String detail, Date createTime) {
    }

    /** 刚建好时给一次，token 是原文 */
    public record Created(String token, TokenVO info) {
    }
}
