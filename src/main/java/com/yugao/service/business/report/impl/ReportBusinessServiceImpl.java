package com.yugao.service.business.report.impl;

import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.comment.Comment;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.service.data.chat.PrivateMessageService;
import com.yugao.domain.chat.PrivateMessage;
import java.util.List;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.converter.ReportConverter;
import com.yugao.domain.report.Report;
import com.yugao.dto.report.HandleReportDTO;
import com.yugao.dto.report.ReportDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.report.ReportBusinessService;
import com.yugao.service.data.report.ReportService;
import com.yugao.service.handler.EventHandler;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.report.ReportListVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RequestParam;

@Service
@RequiredArgsConstructor
public class ReportBusinessServiceImpl implements ReportBusinessService {

    private final ReportService reportService;
    private final VOBuilder voBuilder;
    private final EventHandler eventHandler;
    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final PrivateMessageService privateMessageService;

    @Override
    public ResponseEntity<ResultFormat> submitReport(ReportDTO dto) {
        Long curUserId = SecurityUtils.mustGetLoginUserId();
        // 只能举报还在的帖子和回复
        PrivateMessage message = null;
        if (dto.getTargetType() == EntityTypeEnum.POST) {
            if (discussPostService.getDiscussPostById(dto.getTargetId()) == null)
                throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        } else if (dto.getTargetType() == EntityTypeEnum.COMMENT) {
            if (commentService.findCommentsByIds(List.of(dto.getTargetId())).isEmpty())
                throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        } else if (dto.getTargetType() == EntityTypeEnum.MESSAGE) {
            // 只能举报别人发给自己的
            message = privateMessageService.getById(dto.getTargetId());
            if (message == null || !curUserId.equals(message.getReceiverId()))
                throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        } else {
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        }
        if (reportService.isPending(curUserId, dto.getTargetType(), dto.getTargetId()))
            return ResultResponse.success(null);
        Report rep = ReportConverter.toReport(dto);
        if (message != null) {
            rep.setTargetUserId(message.getSenderId());
            rep.setSnapshot(message.getContent());
        }
        rep.setReporterId(curUserId);
        reportService.addReport(rep);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> getAllReport(Integer currentPage, Integer pageSize, StatusEnum status) {

        ReportListVO reportListVO = new ReportListVO();
        reportListVO.setCurrentPage(currentPage);
        reportListVO.setPageSize(pageSize);
        reportListVO.setTotalRows(reportService.countAllReports(status));
        reportListVO.setReports(
                voBuilder.assembleReportInfoVOList(reportService.getAllReports(currentPage, pageSize, status))
        );
        return ResultResponse.success(reportListVO);
    }

    @Override
    public ResponseEntity<ResultFormat> handleReport(HandleReportDTO dto) {

        Report rep = reportService.getReportById(dto.getId());
        if (rep == null)
            throw new BusinessException(ResultCodeEnum.REPORT_NOT_FOUND);
        if (rep.getStatus() != StatusEnum.PENDING)
            throw new BusinessException(ResultCodeEnum.REPORT_ALREADY_HANDLED);
        rep.setHandlerId(SecurityUtils.mustGetLoginUserId());
        rep.setHandleNote(dto.getHandleNote() == null ? "" : dto.getHandleNote().trim());
        if (dto.getIsApproved())
            rep.setStatus(StatusEnum.APPROVED);
        else
            rep.setStatus(StatusEnum.REJECTED);

        reportService.updateReport(rep);
        note(rep, dto.getIsApproved());
        // TODO: 发送系统通知给指定用户
        eventHandler.notifyHandleReport(rep.getReporterId(), rep);
        return ResultResponse.success(null);
    }

    /** 私信的内容不写进记录，别的管理员不一定该看到 */
    private void note(Report rep, boolean approved) {
        if (rep.getTargetType() == EntityTypeEnum.POST) {
            DiscussPost post = discussPostService.getDiscussPostById(rep.getTargetId());
            AdminNote.about(AdminNote.POST, rep.getTargetId(), post == null ? null : post.getTitle());
        } else if (rep.getTargetType() == EntityTypeEnum.COMMENT) {
            Comment comment = commentService.findCommentById(rep.getTargetId());
            AdminNote.about(AdminNote.COMMENT, rep.getTargetId(), comment == null ? null : comment.getContent());
            AdminNote.add("postId", comment == null ? null : comment.getPostId());
        } else {
            AdminNote.about(AdminNote.MESSAGE, rep.getTargetId(), null);
        }
        AdminNote.add("approved", approved);
        AdminNote.add("reason", rep.getReason());
        AdminNote.add("note", rep.getHandleNote());
    }
}
