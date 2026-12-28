package com.yugao.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.yugao.exception.BusinessException;
import lombok.Getter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 令牌能做的事。每一样只带上它用得到的那几个权限，主人自己没有的权限，令牌也不会有。
 * 改资料、改密码、管理令牌和管理员的权限都不在这里，所以令牌怎么都拿不到。
 */
@Getter
public enum TokenScopeEnum {
    /** 看帖子、搜索、看好友列表 */
    READ("user:info:own"),
    /** 发帖和回复 */
    POST("post:publish", "comment:publish:topost", "comment:publish:tocomment"),
    /** 看私信，给好友发私信 */
    MESSAGE("chat:sessions:own", "chat:session-message:own", "chat:session-init:own"),
    /** 上传图片、视频和文件 */
    UPLOAD,
    /** 点赞、收藏，关注人、板块和话题 */
    REACT("like:post", "like:comment"),
    /** 看通知，标为已读 */
    NOTIFY("notification:all:own", "notification:unread:own", "notification:mark-read-system:own", "notification:mark-read-all:own");

    private final Set<String> permissions;

    TokenScopeEnum(String... permissions) {
        this.permissions = Set.of(permissions);
    }

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** 写在接口上的权限名，见 controller/open */
    public String authority() {
        return "scope:" + code();
    }

    @JsonCreator
    public static TokenScopeEnum of(String code) {
        return Arrays.stream(values()).filter(scope -> scope.code().equals(code)).findFirst()
                .orElseThrow(() -> new BusinessException(ResultCodeEnum.PARAMETER_ERROR));
    }

    public static List<TokenScopeEnum> parse(String text) {
        return Arrays.stream(text.split(",")).filter(code -> !code.isEmpty()).map(TokenScopeEnum::of).toList();
    }

    public static String join(Set<TokenScopeEnum> scopes) {
        return Arrays.stream(values()).filter(scopes::contains).map(TokenScopeEnum::code).collect(Collectors.joining(","));
    }
}
