package com.yugao.vo.play;

import com.yugao.enums.BountyStatusEnum;
import com.yugao.vo.user.SimpleUserVO;

import java.util.Date;

/**
 * 帖子页上的悬赏。
 * commentId 是砖给了哪条回复，那条已经删了就是 null；answer 是它的开头一段；picked 是不是楼主自己挑的；
 * answers 是有几条别人的回复，只在还没有结果时数。
 */
public record BountyVO(int amount, BountyStatusEnum status, Date deadline, Long commentId, SimpleUserVO winner, String answer, boolean picked, long answers) {

    /** 列表卡片上只要这两样 */
    public record Card(int amount, BountyStatusEnum status) {}
}
