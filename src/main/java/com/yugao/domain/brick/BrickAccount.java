package com.yugao.domain.brick;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("brick_account")
public class BrickAccount {

    @TableId(type = IdType.INPUT)
    private Long userId;
    private Long balance;
    private LocalDate checkInDate;
    private Integer checkInStreak;
}
