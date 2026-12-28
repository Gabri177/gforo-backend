package com.yugao.vo.post;

import java.util.Date;

/** @param postId 打开以后是哪个帖子，还没打开就是空的 */
public record CapsuleVO(Long id, String title, Long boardId, String boardName, Date openTime, Date createTime, String status, Long postId) {}
