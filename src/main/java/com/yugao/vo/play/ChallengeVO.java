package com.yugao.vo.play;

import com.yugao.vo.user.SimpleUserVO;

import java.util.List;

/**
 * @param goal     每天要做到什么，和标题一样就是空的
 * @param needed   一共要打多少天才算坚持下来
 * @param joinDays 一队成立以后头几天还能加入
 * @param people   正在参加的人
 * @param finished 坚持下来过的人次
 * @param mine     我在的队；没有正在参加的，就是我上次结束了的那一队；都没有是空的
 */
public record ChallengeVO(String goal, int days, int size, int needed, int joinDays, int people, int finished, Mine mine, Teams others) {

    /** @param day 今天是第几天，从 1 开始；done 是已经结束了 */
    public record Mine(Long id, int number, int day, String endDate, int checkIns, int seats, boolean done, List<Mate> mates) {}

    /**
     * @param marks  从第一天到今天，每天一个字：1 打了，0 没打
     * @param today  今天打了没有
     * @param note   今天留的一句话
     * @param nudged 今天已经有人提醒过了
     */
    public record Mate(SimpleUserVO user, boolean me, String marks, boolean today, String note, boolean nudged, boolean finished) {}

    /** @param more 后面还有 */
    public record Teams(List<Team> list, boolean more) {}

    /** @param seats 现在还能加入几个人，不能加入是 0；today 是今天打了的人数 */
    public record Team(Long id, int number, int day, int checkIns, int today, int seats, boolean done, List<SimpleUserVO> members) {}

    /** 列表卡片上用的 */
    public record Card(int days, int size, int people, int finished) {}
}
