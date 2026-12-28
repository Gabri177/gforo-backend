package com.yugao.vo.board;

import java.util.Date;
import com.yugao.vo.post.CurrentPageItemVO;
import com.yugao.vo.post.SimpleDiscussPostVO;
import lombok.Data;

@Data
public class BoardInfosItemVO {

    private Long id;

    private String name;

    private String description;

    private String iconUrl;

    private Long postCount; // 帖子总数

    private Long commentCount;

    private CurrentPageItemVO latestPost; // 最新帖子

    private Boolean anonymous; // 不显示是谁写的
    private Date closeTime; // 到这时候自动封存，空就是一直开着
    private Long categoryId; // 属于哪个大分类，0 表示没分
}
