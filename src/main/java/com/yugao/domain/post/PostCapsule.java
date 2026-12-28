package com.yugao.domain.post;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/** 时间胶囊：写好封起来，到时候自己变成帖子。 */
@Data
@TableName("post_capsule")
public class PostCapsule {
    public static final String BURIED = "BURIED", OPENED = "OPENED", STUCK = "STUCK";

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long boardId;
    private String title;
    private String post;
    private Date openTime;
    private Date createTime;
    private String status;
    private Long postId;
}
