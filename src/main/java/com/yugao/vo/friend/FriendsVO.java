package com.yugao.vo.friend;

import java.util.List;

public record FriendsVO(List<FriendVO> friends, long totalRows) {
}
