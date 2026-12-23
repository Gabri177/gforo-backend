package com.yugao.domain.board;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("board_category")
public class BoardCategory {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private Integer sort;
}
