package com.yugao.vo.layout;

import com.yugao.vo.post.CurrentPageItemVO;
import lombok.Data;
import java.util.List;

@Data
public class CarouselVO {

    private Long id;
    private String imageUrl;
    private String title;
    private String description;
    private String targetUrl;
    private String createdAt;
    private String updatedAt;

    private boolean openPost; // 点公告直接打开第一个帖子
    private List<CurrentPageItemVO> posts; // 带上的帖子，已经看不到的不在里面
    private int missingPosts; // 有几个帖子已经看不到了，给站长提个醒
}
