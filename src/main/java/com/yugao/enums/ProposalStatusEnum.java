package com.yugao.enums;

import com.baomidou.mybatisplus.annotation.IEnum;
import lombok.RequiredArgsConstructor;

/** 接口里直接用名字，数据库里存数字。OPEN 必须是 1，表里的唯一索引靠它判断。 */
@RequiredArgsConstructor
public enum ProposalStatusEnum implements IEnum<Integer> {
    /** 提议的人自己取消 */
    CANCELLED(0),
    OPEN(1),
    /** 凑够了，板块已经建好 */
    BUILT(2),
    /** 管理员驳回，或者同名的板块已经有了 */
    REJECTED(3),
    EXPIRED(4);

    private final Integer value;

    @Override
    public Integer getValue() {
        return value;
    }
}
