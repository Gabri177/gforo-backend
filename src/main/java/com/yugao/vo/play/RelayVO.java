package com.yugao.vo.play;

import com.yugao.vo.user.SimpleUserVO;

import java.util.Date;
import java.util.List;

/**
 * @param chapters 一共接几段，不算开头
 * @param round    正在接第几段；写完了是最后一段的下一段
 * @param phase    OPEN 正在写和投；WAITING 还没人接，有人写了才开始算时间；COUNTING 时间到了，马上换轮；DONE 写完了
 * @param mine     我这一轮写的，没写是空的
 * @param voted    我这一轮投给了哪一段
 * @param moderate 我是版主，接进故事里的也能撤
 */
public record RelayVO(int hours, int chapters, int round, Date roundEnd, String phase, List<Passage> story,
                      Candidates candidates, Passage mine, Long voted, boolean moderate) {

    /** @param removed 被楼主或版主撤下来了，只有自己看得到 */
    public record Passage(Long id, int round, SimpleUserVO author, String content, int votes, boolean mine, boolean removed) {}

    public record Candidates(int total, List<Passage> list) {}

    /** 列表卡片上用的 */
    public record Card(int chapters, int round, int written, int candidates, Date roundEnd, boolean done) {}
}
