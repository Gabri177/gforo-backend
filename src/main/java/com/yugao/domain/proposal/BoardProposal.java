package com.yugao.domain.proposal;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.yugao.enums.ProposalStatusEnum;
import lombok.Data;

import java.util.Date;

@Data
@TableName("board_proposal")
public class BoardProposal {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String name;
    private String description;
    private Integer goal;
    private Integer perPerson;
    private Integer raised;
    private Integer backers;
    private ProposalStatusEnum status;
    private Long boardId;
    private String closeNote;
    private Date createTime;
    private Date deadline;
    private Date finishTime;
}
