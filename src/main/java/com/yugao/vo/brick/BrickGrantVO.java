package com.yugao.vo.brick;

import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;

import java.util.Date;

/** 一次发放。发给所有人时 people 大于 1，user 为空。 */
@Data
public class BrickGrantVO {
    private Long id;
    private Long operatorId;
    private Long userId;
    private Integer people;
    private Integer amount;
    private String note;
    private Date createTime;
    private SimpleUserVO operator;
    private SimpleUserVO user;
}
