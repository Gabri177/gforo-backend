package com.yugao.domain.layout;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 公告里带的一个帖子。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CarouselPost {

    private Long carouselId;
    private Long postId;
}
