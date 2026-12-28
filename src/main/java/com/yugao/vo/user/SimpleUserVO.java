package com.yugao.vo.user;

import lombok.Data;

@Data
public class SimpleUserVO {

    private Long id;
    private String username;
    private String headerUrl;
    private String nickname;
    private Integer expPoints;

    /** 匿名板块里才有：用哪个代号，-1 是还没有代号。这时上面几样都是空的 */
    private Integer alias;

    /** 匿名板块里才有：是不是正在看的人自己写的 */
    private Boolean mine;
}
