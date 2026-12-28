package com.yugao.service.business.admin;

import com.yugao.result.ResultFormat;
import org.springframework.http.ResponseEntity;

public interface AdminCommentService {

    ResponseEntity<ResultFormat> getCommentList(Long boardId, int page, int size);

    ResponseEntity<ResultFormat> deleteComment(Long commentId);
}
