package com.yugao.vo.post;

import lombok.Data;

import java.util.Date;

@Data
public class SimpleDiscussPostVO {

    private Long id; // 帖子Id

    private String title;

    private String content;

    private Integer type; // 帖子类型，0-普通，1-置顶 2-精华

    private Integer status; // 帖子状态，0-正常，1-删除

    private Date createTime;

    private Double score;

    private Long boardId; // 板块Id
    private Date lastReplyTime; // 最近一次回复，没人回复时等于发帖时间
    private Date writtenTime; // 时间胶囊才有：当初是什么时候写的
    private Boolean locked; // 锁上了，不能再回复
    private String via; // 是哪个令牌代发的，自己发的是空的。匿名板块里只有空字，不说名字
}
