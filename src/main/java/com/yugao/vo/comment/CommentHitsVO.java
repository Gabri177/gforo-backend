package com.yugao.vo.comment;

import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;
import java.util.Date;
import java.util.List;

@Data
public class CommentHitsVO {

    private Long totalRows;
    private List<Hit> hits;

    @Data
    public static class Hit {
        private Long id;
        private String content;
        private Date createTime;
        private SimpleUserVO author;
        private Long postId;
        private String postTitle;
        private Long boardId;
    }
}
