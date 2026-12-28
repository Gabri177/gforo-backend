package com.yugao.vo.friend;

import com.yugao.vo.user.SimpleUserVO;

import java.util.Date;

/** 好友新发的帖子或回复。commentId 是空的就是帖子。 */
public record FriendActivityVO(SimpleUserVO user, Long postId, String postTitle, Long commentId, String content, Date createTime) {
}
