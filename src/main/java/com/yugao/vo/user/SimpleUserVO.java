package com.yugao.vo.user;

import lombok.Data;

@Data
public class SimpleUserVO {

    private Long id;
    private String username;
    private String headerUrl;
    private String nickname;
    private Integer expPoints;
}
