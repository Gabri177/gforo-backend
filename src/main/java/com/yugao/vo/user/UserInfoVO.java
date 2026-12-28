package com.yugao.vo.user;

import com.yugao.vo.moderation.MuteVO;
import com.yugao.enums.StatusEnum;
import com.yugao.vo.auth.AccessControlVO;
import com.yugao.vo.title.SimpleTitleVO;
import lombok.Data;

import java.util.Date;

@Data
public class UserInfoVO {

    private Long id;

    private String username;

    private String email;

    private String headerUrl;

    private String bio;

    private StatusEnum status;

    private Date createdAt;

    private Long postCount;

    private Long commentCount;

    private String nickname;

    private AccessControlVO accessControl;

    private Integer getLikeCount;

    private Integer expPoints;

    private SimpleTitleVO title;
    // 下面几样只有本人看得到
    private MuteVO mute; // 正在禁言才有
    private Boolean hasPassword;
    private String googleEmail;
}
