package com.yugao.vo.post;

import com.yugao.vo.comment.CommentVO;
import com.yugao.vo.title.SimpleTitleVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class PostDetailVO {

    private Long id;
    private String title;
    private String content;
    private Date createTime;
    private Integer likeCount;
    private Boolean isLike;
    private SimpleUserVO author; // 作者（简略版用户信息）
    private SimpleTitleVO authorTitle; // 作者的头衔
    private List<CommentVO> replies; // 回复列表
    private Long boardId; // 所属板块，仅原帖有值

    private Boolean favorite; // 我收藏了，仅原帖有值

    private Boolean onlyAuthor; // 收藏了，而且只在楼主更新时提醒，仅原帖有值
    private PlayVO play; // 用的是哪种玩法，仅原帖有值
    private Date writtenTime; // 时间胶囊才有：当初是什么时候写的
    private Integer egg; // 盖成的那一刻正好是整数层：100、666、整千
    private Long number; // 只看楼主时才有：原来是第几层
    private PollVO poll; // 投票，仅原帖有值

    private List<SimpleUserVO> mentions; // 正文里 @ 到的人
    private Integer type; // 帖子类型，0-普通，1-置顶 2-精华
    private Boolean locked; // 锁上了，不能再回复，仅原帖有值
    private String via; // 是哪个令牌代发的，自己发的是空的。匿名板块里只有空字，不说名字
}
