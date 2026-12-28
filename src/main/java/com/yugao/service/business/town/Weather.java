package com.yugao.service.business.town;

import com.yugao.enums.ReactionKindEnum;
import com.yugao.mapper.town.TownMapper.Busiest;

import java.util.Map;

/**
 * 论坛天气。只看真实的数字，从上往下第一条对上的算。
 * why 说明为什么是这个天气，count 是那句话里的数，post 是正在热闹的那个帖子（没有就是 null）。
 */
public record Weather(Sky sky, Why why, long count, Post post) {

    public enum Sky { METEOR, RAIN, FOG, SUNNY, BREEZE }

    public enum Why {
        /** 今天说的话，比最近一个月里哪一天都多 */
        RECORD,
        /** 有个帖子里，几个人来来回回说了很多 */
        DEBATE,
        PUZZLED,
        SILENT,
        /** 比平时少很多 */
        SLOW,
        LAUGH,
        /** 比平时多很多 */
        LIVELY,
        /** 话不多，赞很多 */
        WARM,
        STEADY
    }

    public record Post(Long id, String title) {}

    /** 往回看几个小时 */
    public static final int HOURS = 3;

    /**
     * @param said     这几个小时说了多少句，帖子和回复都算
     * @param usual    平时这么长的时间里说多少句
     * @param today    今天到现在说了多少句
     * @param best     最近一个月里，今天以前最多的那一天
     * @param days     今天以前，有几天有人说过话
     */
    public record Air(long said, double usual, long likes, Map<ReactionKindEnum, Long> feelings, long today, long best, long days, Busiest busiest) {

        long feel(ReactionKindEnum... kinds) {
            long sum = 0;
            for (ReactionKindEnum kind : kinds)
                sum += feelings.getOrDefault(kind, 0L);
            return sum;
        }
    }

    public static Weather of(Air air) {
        Post busiest = air.busiest() == null || air.busiest().replies() < 3 ? null : new Post(air.busiest().postId(), air.busiest().title());
        // 刚开张的论坛每天都是新纪录，过几天再说
        if (air.days() >= 5 && air.today() >= 20 && air.today() > air.best())
            return new Weather(Sky.METEOR, Why.RECORD, air.today(), busiest);

        long laughs = air.feel(ReactionKindEnum.LAUGH);
        long puzzled = air.feel(ReactionKindEnum.PUZZLED);
        // 几个人来回说了很多句。大家在笑的，不算吵
        if (busiest != null && air.busiest().replies() >= 12 && air.busiest().people() >= 2
                && air.busiest().replies() >= 3 * air.busiest().people() && laughs < Math.max(3, puzzled + 1))
            return new Weather(Sky.RAIN, Why.DEBATE, air.busiest().replies(), busiest);
        if (puzzled >= 5 && puzzled > laughs + air.feel(ReactionKindEnum.CHEER, ReactionKindEnum.TOUCHED, ReactionKindEnum.LEARNED))
            return new Weather(Sky.RAIN, Why.PUZZLED, puzzled, busiest);

        if (air.said() == 0)
            return new Weather(Sky.FOG, Why.SILENT, HOURS, null);
        if (air.usual() >= 4 && air.said() < air.usual() / 4)
            return new Weather(Sky.FOG, Why.SLOW, air.said(), busiest);

        if (laughs >= 5)
            return new Weather(Sky.SUNNY, Why.LAUGH, laughs, busiest);
        if (air.said() >= Math.max(6, air.usual() * 1.5))
            return new Weather(Sky.SUNNY, Why.LIVELY, air.said(), busiest);
        if (air.likes() >= 10 && air.likes() >= air.said())
            return new Weather(Sky.SUNNY, Why.WARM, air.likes(), busiest);
        return new Weather(Sky.BREEZE, Why.STEADY, air.said(), busiest);
    }
}
