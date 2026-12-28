package com.yugao.enums;

import com.baomidou.mybatisplus.annotation.IEnum;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.yugao.exception.BusinessException;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum NotificationTypeEnum implements IEnum<Integer> {

    COMMENT_COMMENT(0, "评论评论"),
    COMMENT_POST(1, "帖子评论"),
    LIKE(2, "点赞"),
    FOLLOW(3, "关注"),
    MESSAGE(4, "私信"),
    SYSTEM(5, "系统通知"),
    ADMIN(6, "管理员通知"),
    BRICK(7, "收到或退回砖"),
    MENTION(8, "有人 @ 你"),
    FAVORITE(9, "收藏的帖子有新回复"),
    QUOTE(10, "有人引用了你的帖子"),
    REACTION(11, "有人用表情回应了你"),
    PLAY(12, "悬赏、辩论这些玩法有了进展"),
    FRIEND(20, "成为好友了"),
    CONNECT(30, "命令行或 agent 的连接有了变化");


    private final Integer value;
    private final String description;

    @JsonValue
    @Override
    public Integer getValue() {
        return this.value;
    }

    @JsonCreator
    public static NotificationTypeEnum fromValue(Integer value) {
        for (NotificationTypeEnum type : NotificationTypeEnum.values()) {
            if (type.getValue().equals(value)) {
                return type;
            }
        }
        throw new BusinessException(ResultCodeEnum.INVALID_NOTIFICATION_TYPE);
    }
}
