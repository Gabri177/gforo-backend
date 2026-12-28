package com.yugao.enums;

/** 帖子的玩法，一个帖子最多一种。名字存进数据库，也直接给前端。 */
public enum PlayKindEnum {
    /** 悬赏：押上砖，采纳谁的回答砖就归谁 */
    BOUNTY,
    /** 辩论：正反两方，回复前先选边 */
    DEBATE,
    /** 预言：写下预测，到期大家投票说没说中 */
    PROPHECY,
    /** 故事接龙：每一轮大家各写一段，得票最多的接上去 */
    RELAY,
    /** 组队打卡 */
    CHALLENGE
}
