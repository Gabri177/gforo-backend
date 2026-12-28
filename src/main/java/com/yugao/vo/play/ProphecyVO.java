package com.yugao.vo.play;

import java.util.Date;

/**
 * @param statement 发帖时写下的预言。和标题一样就是空的，不用说两遍；后来改了标题，这里还是当初说的
 * @param checkDate 揭晓那天的日期，按论坛所在的时区，不管看的人在哪里都是同一天
 * @param phase    OPEN 还没到日子；CHECKING 正在投票；COUNTING 投完了，马上有结果；SETTLED 有结果了
 * @param result   RIGHT 说中了；WRONG 没说中；UNSURE 票不够或者打平。没有结果时是空的
 * @param mine     我信不信，没表态是空的
 * @param judged   我投了说中还是没说中，没投是空的
 * @param right    说中了的票。还在投的时候，自己投了才看得到，不然容易跟着别人投
 * @param voters   有多少人投了说中没说中
 */
public record ProphecyVO(String statement, String checkDate, Date checkTime, Date settleTime, String phase, String result,
                         int believe, int doubt, Boolean mine, Boolean judged, Integer right, Integer wrong, int voters) {

    /** 列表卡片上用的 */
    public record Card(String checkDate, Date checkTime, String phase, String result, int believe, int doubt) {}
}
