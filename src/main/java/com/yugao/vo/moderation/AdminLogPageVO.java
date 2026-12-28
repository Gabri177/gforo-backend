package com.yugao.vo.moderation;

import com.yugao.enums.AdminActionEnum;
import com.yugao.vo.user.SimpleUserVO;

import java.util.Date;
import java.util.List;

/** people 是做过管理操作的所有人，筛选用。 */
public record AdminLogPageVO(long totalRows, List<Row> logs, List<SimpleUserVO> people) {

    public record Row(Long id, SimpleUserVO actor, AdminActionEnum action, String targetType, Long targetId,
                      String targetName, String detail, Date createTime) {}
}
