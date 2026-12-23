package com.yugao.enums;

import lombok.Getter;

/** 砖为什么变多或变少。名字存进数据库，也直接给前端，前端按它显示文字。 */
@Getter
public enum BrickReasonEnum {
    /** 第一次用到砖时送的，老用户也有 */
    WELCOME(20, 0),
    /** 每天第一次来，连续来的话每天多 1 块，见 BrickService.checkInAmount */
    CHECK_IN(5, 1),
    POST(5, 3),
    REPLY(1, 10),
    LIKED(1, 20),
    /** 帖子或回复删掉了，收回当时给的 */
    UNDO,
    /** 管理员发的，负数是扣的 */
    GRANT,
    TIP_OUT,
    TIP_IN,
    /** 给建板块的提议添砖 */
    BACK,
    /** 提议没建成，或自己撤回 */
    REFUND;

    /** 每次给多少，0 表示数量不固定 */
    private final int amount;
    /** 每天最多给几次，0 表示不按天算 */
    private final int dailyLimit;

    BrickReasonEnum() {
        this(0, 0);
    }

    BrickReasonEnum(int amount, int dailyLimit) {
        this.amount = amount;
        this.dailyLimit = dailyLimit;
    }
}
