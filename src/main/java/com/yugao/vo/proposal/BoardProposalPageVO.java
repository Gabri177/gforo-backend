package com.yugao.vo.proposal;

import java.util.List;

/**
 * @param goal  现在新提议要凑多少砖
 * @param stake 提议的人先垫多少
 * @param days  多少天内要凑够
 * @param hasOpen 我是不是已经有一个正在凑砖的提议，有的话暂时不能再提
 */
public record BoardProposalPageVO(long totalRows, List<BoardProposalVO> proposals, int goal, int stake, int days, boolean hasOpen) {
}
