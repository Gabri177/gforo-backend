package com.yugao.security;

import com.yugao.domain.token.AccessToken;
import com.yugao.enums.TokenScopeEnum;
import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 拿着令牌来的。是替这个人做事，但能做的只有令牌上选的那几样，而且这个人自己也得有这个权限。
 * 身份一律当成普通成员，所以凡是看级别的地方，令牌也没有管理员的份。
 */
@Getter
@EqualsAndHashCode(callSuper = true)
public class TokenUser extends LoginUser {

    private static final int MEMBER_LEVEL = 3;

    private final Long tokenId;
    private final String tokenName;
    /** 命令行或 agent 在网页上点过“连上”的，是哪一条连接。自己动手建的令牌是 null */
    private final Long connectionId;
    private final Set<TokenScopeEnum> scopes;

    public TokenUser(Long userId, String username, AccessToken token, Collection<String> own) {
        super(userId, username, null, MEMBER_LEVEL, null, allowed(TokenScopeEnum.parse(token.getScopes()), own));
        this.tokenId = token.getId();
        this.tokenName = token.getName();
        this.connectionId = token.getConnectionId();
        this.scopes = Set.copyOf(TokenScopeEnum.parse(token.getScopes()));
    }

    /** 令牌选的和本人有的，两边都有才算。再加上 scope: 开头的，开放接口用它来认。 */
    static List<String> allowed(List<TokenScopeEnum> scopes, Collection<String> own) {
        Set<String> mine = new HashSet<>(own);
        return Stream.concat(scopes.stream().map(TokenScopeEnum::authority),
                scopes.stream().flatMap(scope -> scope.getPermissions().stream()).filter(mine::contains)).distinct().toList();
    }

    public boolean can(TokenScopeEnum scope) {
        return scopes.contains(scope);
    }
}
