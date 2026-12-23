package com.yugao.service.data.title;


import java.util.List;

public interface UserTitleService {

    Long getUserTitlesCount(Long userId);

    List<Long> getTitleIdsByUserId(Long userId);

    void deleteUserTitleByTitleId(Long titleId);

    void deleteUserTitle(Long userId, Long titleId);
}
