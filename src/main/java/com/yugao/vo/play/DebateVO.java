package com.yugao.vo.play;

import com.yugao.enums.DebateSideEnum;
import com.yugao.vo.user.SimpleUserVO;

import java.util.Date;
import java.util.Map;

/**
 * 帖子页上的辩论。
 * mine 是我站哪边，没选是 null；spoke 是我在帖子里说过话；sides 是说过话的人各站哪边，键是 u 加用户编号，匿名板块里是 a 加代号；
 * best 是两边获赞最多的回复。
 */
public record DebateVO(String a, String b, Score score, Date deadline, DebateSideEnum mine, boolean maySwitch, boolean spoke,
                       Map<String, DebateSideEnum> sides, Map<DebateSideEnum, Line> best) {

    /** switched 是有几个人改过主意；over 是已经结束，不能再选 */
    public record Score(long a, long b, long switched, boolean over) {}

    public record Line(Long commentId, SimpleUserVO author, String content, int likes) {}

    public record Card(String a, String b, long votesA, long votesB, boolean over) {}
}
