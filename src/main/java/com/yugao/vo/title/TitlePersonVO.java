package com.yugao.vo.title;

import lombok.Data;

import java.util.Date;

@Data
public class TitlePersonVO {

    private Long id;
    private String username;
    private String nickname;
    private String headerUrl;
    private Boolean owned;
    private Boolean wearing;
    private Date gainTime;
}
