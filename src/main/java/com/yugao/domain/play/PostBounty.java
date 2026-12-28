package com.yugao.domain.play;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.BountyStatusEnum;
import lombok.Data;

import java.util.Date;

@Data
@TableName("post_bounty")
public class PostBounty {

    @TableId(type = IdType.INPUT)
    private Long postId;
    private Long userId;
    private Integer amount;
    private BountyStatusEnum status;
    private Date deadline;
    /** 押了第几次，从 0 开始。每次在砖的明细里各有一个键，不会多押，也不会多退 */
    private Integer round;
    private Long commentId;
    private Long winnerId;
    private Boolean picked;
    private Date finishTime;
}
