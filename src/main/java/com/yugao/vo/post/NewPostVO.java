package com.yugao.vo.post;

import com.yugao.vo.user.SimpleUserVO;

/** 推给列表页的新帖：只有是谁、在哪个板块，内容由页面自己来取。帖子被删时只有 id。 */
public record NewPostVO(Long id, Long boardId, SimpleUserVO user) {
}
