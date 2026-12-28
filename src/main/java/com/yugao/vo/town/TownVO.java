package com.yugao.vo.town;

import com.yugao.service.business.town.Weather;

import java.util.Date;
import java.util.List;

/** 小镇：现在的天气，和每个板块长到多大了。画成什么样由网站决定。 */
public record TownVO(Weather weather, List<District> districts) {

    /** lately 开头的是最近 7 天，today 是今天的帖子加回复 */
    public record District(Long id, String name, Long categoryId, boolean anonymous, Date closeTime,
                           long posts, long replies, long bricks,
                           long latelyPosts, long latelyReplies, long latelyBricks, long today) {}
}
