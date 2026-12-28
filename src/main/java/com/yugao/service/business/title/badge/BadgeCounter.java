package com.yugao.service.business.title.badge;

import com.yugao.enums.TitleConditionTypeEnum;

import java.util.List;

/**
 * 一种能自动得到徽章的条件：数到多少就给。
 * 要多一种条件，在 TitleConditionTypeEnum 里加一项，写一个实现并加上 @Component，
 * 再在数目会变多的地方调用 {@link AutoBadges#check}，后台新建称号时就能选它了。
 */
public interface BadgeCounter {

    TitleConditionTypeEnum type();

    /** 这个人现在做到多少了 */
    int count(Long userId);

    /** 已经做到这么多的所有人。新建徽章或改了要求时，直接发给他们 */
    List<Long> reached(int value);
}
