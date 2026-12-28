package com.yugao.dto.system;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CommunitySettingDTO {

    @NotNull @Min(1) @Max(1000)
    private Integer posts; // 每 10 分钟最多发几个帖子

    @NotNull @Min(1) @Max(1000)
    private Integer replies; // 每分钟最多回复几条

    @NotNull @Min(1) @Max(1000)
    private Integer messages; // 每分钟最多发几条私信

    @NotNull @Min(1) @Max(10000)
    private Integer dayPosts; // 一天最多发几个帖子

    @NotNull @Min(1) @Max(10000)
    private Integer dayReplies; // 一天最多回复几条

    @NotNull @Min(1) @Max(10000)
    private Integer dayMessages; // 一天最多发几条私信

    @NotNull @Min(0) @Max(20)
    private Integer treasures; // 每天在帖子里藏几块金砖，0 是不玩

    @NotNull @Min(1) @Max(1000)
    private Integer treasureBricks; // 一块金砖值多少砖

    @NotNull @Size(max = 10000)
    private String words; // 过滤词，一行一个

    @NotNull @Size(max = 10000)
    private String rules; // 社区规则，空的话显示网站自带的

    @NotNull @Size(max = 10000)
    private String privacy; // 隐私说明，空的话显示网站自带的
}
