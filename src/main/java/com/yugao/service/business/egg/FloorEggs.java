package com.yugao.service.business.egg;

import com.yugao.domain.comment.Comment;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.mapper.egg.FloorEggMapper;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.title.badge.AutoBadges;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * 抢楼彩蛋：盖到第 100、666 层和每一千层时，记下是谁盖的，送一个徽章。
 * 层数以盖成的那一刻为准，记过就不再变：以后前面的楼删了、又盖到同一层，也不会再送一次。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FloorEggs {

    /** 几个人同时回复时，最后写进数据库的不一定是整数层，所以过了这么几层以内都看一眼有没有漏记 */
    private static final int LOOK_BACK = 20;

    private final FloorEggMapper mapper;
    private final Anonymity anonymity;
    private final AutoBadges autoBadges;

    /** 不大于 floors 的最近一个整数层，太远了或者还没到就是 0 */
    static int milestone(int floors) {
        int thousand = floors / 1000 * 1000;
        int found = thousand > 0 && floors - thousand < LOOK_BACK ? thousand : floors >= 666 ? 666 : 100;
        return floors >= found && floors - found < LOOK_BACK ? found : 0;
    }

    static TitleConditionTypeEnum badge(int milestone) {
        return switch (milestone) {
            case 100 -> TitleConditionTypeEnum.FLOOR_100;
            case 666 -> TitleConditionTypeEnum.FLOOR_666;
            default -> TitleConditionTypeEnum.FLOOR_1000;
        };
    }

    /** 又有了一条回复。出错只少了彩蛋，回复照样算发出去了。 */
    public void replied(Comment comment) {
        if (comment.getEntityType() != CommentEntityTypeEnum.POST)
            return;
        try {
            Long post = comment.getPostId();
            int milestone = milestone(mapper.floors(post));
            if (milestone == 0)
                return;
            boolean hidden = anonymity.hides(post);
            if (mapper.keep(post, milestone, milestone - 1, hidden) == 0 || hidden)
                return;
            autoBadges.check(mapper.builder(post, milestone), badge(milestone));
        } catch (RuntimeException e) {
            log.error("Failed to look for an egg in post {}", comment.getPostId(), e);
        }
    }

    /** 这个帖子里，哪几条回复盖成时是整数层。 */
    public Map<Long, Integer> in(Long postId) {
        return mapper.in(postId).stream().collect(Collectors.toMap(FloorEggMapper.Egg::commentId, FloorEggMapper.Egg::milestone, Math::max));
    }
}
