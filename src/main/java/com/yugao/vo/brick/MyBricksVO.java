package com.yugao.vo.brick;

import java.util.List;

/**
 * @param checkedIn 今天来过没有
 * @param streak    连续来了几天，断了就是 0
 * @param nextCheckIn 下一次签到给多少
 */
public record MyBricksVO(long balance, boolean checkedIn, int streak, int nextCheckIn, List<EarnRule> rules) {

    /** @param doneToday 今天已经拿了几次 */
    public record EarnRule(String reason, int amount, int dailyLimit, int doneToday) {
    }
}
