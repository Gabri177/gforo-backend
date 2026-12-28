package com.yugao.enums;

/** 悬赏现在怎么样了。名字存进数据库，也直接给前端。 */
public enum BountyStatusEnum {
    /** 砖押着，等人回答 */
    OPEN,
    /** 砖给了一条回复 */
    PAID,
    /** 到期也没有别人回复，退给楼主了 */
    RETURNED,
    /** 帖子被管理员删了，先退给楼主。恢复时会再押上 */
    WITHDRAWN
}
