package com.yugao.domain.brick;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.BrickReasonEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("brick_log")
public class BrickLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Integer amount;
    private Long balanceAfter;
    private BrickReasonEnum reason;
    private Long refId;
    private String note;
    private Long operatorId;
    private String batch;
    private String uniqueKey;
    private LocalDate day;
    private Date createTime;
}
