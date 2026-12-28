package com.yugao.security;

import com.yugao.domain.token.AccessToken;
import com.yugao.enums.TokenScopeEnum;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** 令牌能做的 = 令牌上选的 ∩ 本人能做的 */
class TokenUserTest {

    /** 站长什么都能做 */
    private static final List<String> ADMIN = List.of("post:publish", "post:delete:any", "post:publish:readonly", "comment:publish:topost", "comment:publish:tocomment", "comment:delete:any",
            "like:post", "like:comment", "user:info:any", "user:info:own", "user:update:any", "user:change-password:own", "chat:sessions:own", "chat:session-message:own", "chat:session-init:own", "role:update:any", "setting:mail");

    private static Set<String> allowed(String scopes, List<String> own) {
        AccessToken token = new AccessToken();
        token.setId(1L);
        token.setName("t");
        token.setScopes(scopes);
        return new TokenUser(1L, "admin", token, own).getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }

    @Test
    void anAdminsTokenIsNotAnAdmin() {
        String everything = TokenScopeEnum.join(Set.of(TokenScopeEnum.values()));
        assertEquals(Set.of("scope:read", "scope:post", "scope:message", "scope:upload", "scope:react", "scope:notify", "user:info:own", "post:publish", "comment:publish:topost",
                "comment:publish:tocomment", "chat:sessions:own", "chat:session-message:own", "chat:session-init:own", "like:post", "like:comment"), allowed(everything, ADMIN));
        assertTrue(allowed(everything, ADMIN).stream().noneMatch(one -> one.contains("any") || one.contains("password") || one.contains("setting") || one.contains("role")));
    }

    @Test
    void whatThePersonMayNotDoTheTokenMayNotEither() {
        assertEquals(Set.of("scope:post", "comment:publish:topost"), allowed("post", List.of("comment:publish:topost", "like:post")));
        assertEquals(Set.of("scope:read"), allowed("read", List.of()));
    }

    /** 凡是看级别的地方，都只当普通成员 */
    @Test
    void itNeverHasARank() {
        AccessToken token = new AccessToken();
        token.setId(1L);
        token.setName("t");
        token.setScopes("read");
        TokenUser user = new TokenUser(1L, "admin", token, ADMIN);
        assertEquals(3, user.getUserLevel());
        assertTrue(user.can(TokenScopeEnum.READ));
        assertFalse(user.can(TokenScopeEnum.POST));
    }

    /** 以后加权限的人，别把管理用的放进来 */
    @Test
    void noScopeCarriesManagementRights() {
        for (TokenScopeEnum scope : TokenScopeEnum.values())
            for (String permission : scope.getPermissions())
                assertTrue(permission.matches("(post|comment):publish(:to\\w+)?|like:\\w+|(user:info|chat:[\\w-]+|notification:[\\w-]+):own"), permission);
        assertEquals(Arrays.asList(TokenScopeEnum.values()), TokenScopeEnum.parse(TokenScopeEnum.join(Set.of(TokenScopeEnum.values()))));
    }
}
