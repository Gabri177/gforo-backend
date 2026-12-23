package com.yugao.vo.brick;

import com.yugao.enums.BrickReasonEnum;
import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;

import java.util.Date;

@Data
public class BrickLogVO {
    private Long id;
    private Integer amount;
    private Long balanceAfter;
    private BrickReasonEnum reason;
    private Long refId;
    private String note;
    /** 送砖、收砖的对方。管理员发的不写是谁。 */
    private SimpleUserVO other;
    private Date createTime;
}
