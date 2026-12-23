package com.yugao.domain.brick;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("brick_tip")
public class BrickTip {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long fromUserId;
    private Long toUserId;
    private Long postId;
    /** 0 表示送给主楼 */
    private Long commentId;
    private Integer amount;
    private Date createTime;
}
