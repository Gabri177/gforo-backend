package com.yugao.vo.post;

import com.yugao.enums.PlayKindEnum;

/** 帖子的玩法，data 是什么样由各种玩法自己定。 */
public record PlayVO(PlayKindEnum kind, Object data) {
}
