package com.yugao.vo.moderation;

import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;

import java.util.Date;
import java.util.List;

/** 被管理员删掉的帖子或回复。 */
public record DeletedPageVO(long totalRows, List<Item> items) {

    @Data
    public static class Item {
        private Long id;
        /** 帖子的标题；回复的话是它所在帖子的标题 */
        private String title;
        private String content;
        private Long postId;
        private Long boardId;
        private Date createTime;
        private Date deleteTime;
        private SimpleUserVO author;
        private SimpleUserVO deletedBy;
        /** 现在不能恢复的原因：POST 要先恢复帖子，FLOOR 要先恢复它回复的那一层，RANK 是级别更高的人删的。能恢复时是 null */
        private String blockedBy;
    }
}
