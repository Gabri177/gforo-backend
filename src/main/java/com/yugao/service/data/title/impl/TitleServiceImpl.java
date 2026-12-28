package com.yugao.service.data.title.impl;

import java.util.stream.Collectors;
import java.util.function.Function;
import java.util.Map;
import java.util.HashMap;
import java.util.Collection;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.yugao.domain.title.Title;
import com.yugao.vo.title.ManagedTitleVO;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.mapper.title.TitleMapper;
import com.yugao.service.data.title.TitleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TitleServiceImpl implements TitleService {

    private final TitleMapper titleMapper;

    @Override
    public Title findTitleByUserId(Long userId) {

        Title title = titleMapper.selectTitleByUserId(userId);
        return title != null ? title : Title.getDefaultTitle();
    }

    @Override
    public Map<Long, Title> findTitlesByUserIds(Collection<Long> userIds) {
        Map<Long, Title> titles = new HashMap<>();
        if (userIds.isEmpty())
            return titles;
        List<TitleMapper.Worn> worn = titleMapper.selectWorn(userIds);
        Map<Long, Title> byId = worn.isEmpty() ? Map.of() : titleMapper.selectBatchIds(worn.stream().map(TitleMapper.Worn::titleId).distinct().toList())
                .stream().collect(Collectors.toMap(Title::getId, Function.identity()));
        userIds.forEach(id -> titles.put(id, Title.getDefaultTitle()));
        worn.stream().filter(one -> byId.containsKey(one.titleId())).forEach(one -> titles.put(one.userId(), byId.get(one.titleId())));
        return titles;
    }

    @Override
    public List<Title> getAllExpTitles() {
        return getTitlesByCondition(TitleConditionTypeEnum.EXP);
    }

    @Override
    public List<Title> getTitlesByCondition(TitleConditionTypeEnum type) {
        LambdaQueryWrapper<Title> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.eq(Title::getConditionType, type);
        queryWrapper.orderByAsc(Title::getConditionValue, Title::getId);
        return titleMapper.selectList(queryWrapper);
    }

    @Override
    public List<Title> getAllTitlesExceptExp() {

        LambdaQueryWrapper<Title> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.ne(Title::getConditionType, TitleConditionTypeEnum.EXP);
        return titleMapper.selectList(queryWrapper);
    }

    @Override
    public List<ManagedTitleVO> getAllWithHolders() {

        return titleMapper.selectAllWithHolders();
    }

    @Override
    public boolean isNameTaken(String name, Long exceptId) {

        LambdaQueryWrapper<Title> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.eq(Title::getName, name).ne(exceptId != null, Title::getId, exceptId);
        return titleMapper.exists(queryWrapper);
    }

    @Override
    public List<Title> getTitlesByIds(List<Long> ids) {

        return ids.isEmpty() ? List.of() : titleMapper.selectByIds(ids);
    }

    @Override
    public Title getTitleById(Long id) {

        return titleMapper.selectById(id);
    }

    @Override
    public void addTitle(Title title) {

        titleMapper.insert(title);
    }

    @Override
    public void delete(Long titleId) {

        titleMapper.deleteById(titleId);
    }

    @Override
    public void updateTitle(Title title) {

        titleMapper.updateById(title);
    }
}
