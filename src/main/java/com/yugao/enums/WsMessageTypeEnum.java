package com.yugao.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum WsMessageTypeEnum {
    LIKE_COMMENT("LIKE_COMMENT", "点赞评论"),
    LIKE_POST( "LIKE_POST", "点赞帖子"),
    COMMENT_COMMENT( "COMMENT_COMMENT", "回复评论"),
    COMMENT_POST("COMMENT_POST", "回复帖子"),
    DELETE_ENTITY( "DELETE_ENTITY", "删除实体"),
    HANDLE_REPORT( "HANDLE_REPORT", "处理举报"),
    REFRESH_USER_INFO( "REFRESH_USER_INFO", "刷新用户信息"),
    SYSTEM( "SYSTEM", "系统消息"),
    HEARTBEAT( "pong", "心跳"),
    CHAT( "CHAT", "聊天"),
    CHAT_SENT( "CHAT_SENT", "私信存好了"),
    CHAT_FAILED( "CHAT_FAILED", "私信没发出去"),
    DELETE_SESSION( "DELETE_SESSION", "删除会话"),
    CHAT_LIMIT( "CHAT_LIMIT", "聊天限制"),
    CHAT_BLOCKED( "CHAT_BLOCKED", "其中一方拉黑了另一方"),
    CHAT_TOO_FAST( "CHAT_TOO_FAST", "发得太快"),
    CHAT_MUTED( "CHAT_MUTED", "正在禁言"),
    CHAT_FRIENDS_ONLY( "CHAT_FRIENDS_ONLY", "对方只收好友的私信"),
    NEW_TITLE( "NEW_TITLE", "新称号"),;

    private final String code;
    private final String description;
}
