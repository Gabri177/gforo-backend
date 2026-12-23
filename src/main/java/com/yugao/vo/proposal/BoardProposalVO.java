package com.yugao.vo.proposal;

import com.yugao.enums.ProposalStatusEnum;
import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;

import java.util.Date;

@Data
public class BoardProposalVO {
    private Long id;
    private String name;
    private String description;
    private Integer goal;
    private Integer perPerson;
    private Integer raised;
    private Integer backers;
    /** 我添了多少，没登录时是 0 */
    private Integer mine;
    private ProposalStatusEnum status;
    private Long boardId;
    private String closeNote;
    private SimpleUserVO author;
    private Date createTime;
    private Date deadline;
    private Date finishTime;
}
