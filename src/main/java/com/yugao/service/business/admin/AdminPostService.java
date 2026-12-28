package com.yugao.service.business.admin;

import com.yugao.result.ResultFormat;
import org.springframework.http.ResponseEntity;

public interface AdminPostService {


    ResponseEntity<ResultFormat> deletePost(Long postId);

    /** 锁上以后不能再回复，能锁这个帖子的人除外 */
    void setLocked(Long postId, boolean locked);
}
