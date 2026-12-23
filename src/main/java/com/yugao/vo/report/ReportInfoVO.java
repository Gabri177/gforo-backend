package com.yugao.vo.report;

import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.vo.comment.SimpleCommentVO;
import com.yugao.vo.post.SimpleDiscussPostVO;
import com.yugao.vo.user.SimpleUserVO;
import jdk.jshell.Snippet;
import lombok.Data;

import java.util.Date;

@Data
public class ReportInfoVO {

    private Long id; // 举报ID
    private SimpleUserVO reporterInfo; // 举报人信息
    private EntityTypeEnum entityType;
    private SimpleDiscussPostVO post;
    private SimpleCommentVO comment;

    private String message; // 被举报的私信原文
    private SimpleUserVO author; // 被举报的内容是谁写的
    private String reason; // 举报详细说明
    private StatusEnum status; // 举报状态
    private String handleNote; // 处理备注
    private Date createTime;

}
