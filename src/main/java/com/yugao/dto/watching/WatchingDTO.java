package com.yugao.dto.watching;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 一台网站服务器报来的：它上面每个帖子有几个人在看。 */
@Data
public class WatchingDTO {

    /** 这台网站启动时随机起的名字 */
    @NotNull
    @Pattern(regexp = "[0-9a-f]{8,32}")
    private String site;

    @NotNull
    @Size(max = 2000)
    private List<Post> posts;

    public record Post(long id, int watching, int typing) {}
}
