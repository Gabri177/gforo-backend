package com.yugao.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.List;

@Data
public class AddCarouselDTO {

    @NotBlank(message = "Image URL cannot be blank")
    @Size(max = 255)
    private String imageUrl; // 图片URL

    @NotBlank(message = "Title cannot be blank")
    @Size(max = 100)
    private String title; // 标题

    @NotBlank(message = "Description cannot be blank")
    @Size(max = 500)
    private String description; // 描述

    @Size(max = 255)
    private String targetUrl; // 目标URL

    @Size(max = 5)
    private List<@NotNull Long> postIds = List.of(); // 带上的帖子，按给的顺序排

    private boolean openPost; // 点公告直接打开第一个帖子
}
