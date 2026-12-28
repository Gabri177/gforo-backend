package com.yugao.vo.post;

import com.yugao.vo.user.SimpleUserVO;
import lombok.Data;

@Data
public class CurrentPageItemVO {

    private SimpleDiscussPostVO discussPosts;

    private SimpleUserVO user;

    // 如果以后要加点赞数、评论数，在这里加字段
    private Integer likeCount;

    private Long commentCount;

    private SimpleUserVO lastReplyUser; // 最近是谁回复的，没人回复时为空

    private PlayVO play; // 用的是哪种玩法，普通帖子为空
    private boolean poll; // 帖子里有投票
}
