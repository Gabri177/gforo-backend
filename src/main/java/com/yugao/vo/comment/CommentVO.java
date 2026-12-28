package com.yugao.vo.comment;

import java.util.List;
import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;

import java.util.Date;

@Data
public class CommentVO {

    private Long id;
    private String content;
    private Date createTime;
    private Integer likeCount;
    private Boolean isLike; // 是否点赞
    private SimpleUserVO targetUserInfo; // 评论的目标用户信息
    private SimpleUserVO author;
    private String quote; // 在说原文里的哪一句
    private Long postId; // 评论的帖子ID
    private List<SimpleUserVO> mentions; // 正文里 @ 到的人
    private String via; // 是哪个令牌代发的，自己发的是空的。匿名板块里只有空字，不说名字
}
