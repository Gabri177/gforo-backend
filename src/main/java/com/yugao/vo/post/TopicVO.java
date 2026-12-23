package com.yugao.vo.post;

import lombok.Data;

/** 一个话题，和用到它的帖子、回复各有多少。 */
@Data
public class TopicVO {

    private String name;
    private long posts;
    private long replies;
}
