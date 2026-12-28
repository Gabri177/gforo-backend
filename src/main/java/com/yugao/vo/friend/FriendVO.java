package com.yugao.vo.friend;

import com.yugao.vo.user.SimpleUserVO;

import java.util.Date;

/** since 是什么时候成为好友的（还不是好友时，是对方什么时候关注我的）。online 是 null 就是不知道：有一方没有打开。 */
public record FriendVO(SimpleUserVO user, Date since, Boolean online) {
}
