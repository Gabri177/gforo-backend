package com.yugao.service.data.title;

import com.yugao.domain.title.Title;
import com.yugao.vo.title.ManagedTitleVO;

import java.util.List;

public interface TitleService {

    Title findTitleByUserId(Long userId);

    List<Title> getAllExpTitles();

    List<Title> getAllTitlesExceptExp();

    List<ManagedTitleVO> getAllWithHolders();

    /** 除了 exceptId 以外，有没有别的称号叫这个名字 */
    boolean isNameTaken(String name, Long exceptId);

    List<Title> getTitlesByIds(List<Long> ids);

    Title getTitleById(Long id);

    void addTitle(Title title);

    void delete(Long titleId);

    void updateTitle(Title title);
}
