package com.yugao.service.business.title.impl;

import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.service.business.moderation.AdminNote;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.converter.TitleConverter;
import com.yugao.domain.file.UploadSize;
import com.yugao.domain.title.UserExpLog;
import com.yugao.domain.title.Title;
import com.yugao.domain.user.User;
import com.yugao.dto.title.AddTitleDTO;
import com.yugao.dto.title.UpdateTitleDTO;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.title.UserTitleMapper;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.file.UploadSettings;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.service.data.title.*;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.validator.UserValidator;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.title.ManagedTitleVO;
import com.yugao.vo.title.TitlePeoplePageVO;
import com.yugao.vo.title.TitlePersonVO;
import com.yugao.vo.title.TitleVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TitleBusinessServiceImpl implements TitleBusinessService {

    /** 自己选了不佩戴 */
    private static final long WEAR_NOTHING = 0;

    private final UserService userService;
    private final UserExpLogService userExpLogService;
    private final UserTitleService userTitleService;
    private final UserTitleMapper userTitleMapper;
    private final TitleService titleService;
    private final EventHandler eventHandler;
    private final UserValidator userValidator;
    private final NotificationService notificationService;
    private final AutoBadges autoBadges;
    private final UploadSettings uploadSettings;

    @Override
    public void addExp(Long userId, int value, String reason, EntityTypeEnum relatedType, Long relatedId) {
        UserExpLog log = new UserExpLog();
        log.setUserId(userId);
        log.setChangeValue(value);
        log.setReason(reason);
        log.setRelatedId(relatedId);
        log.setRelatedType(relatedType);
        userExpLogService.addExpLog(log);
        userService.increaseExp(userId, value);
        refreshUserExpTitle(userId);
    }

    @Override
    public void subtractExp(Long userId, int value, String reason, EntityTypeEnum relatedType, Long relatedId) {
        UserExpLog log = new UserExpLog();
        log.setUserId(userId);
        log.setChangeValue(-value);
        log.setReason(reason);
        log.setRelatedId(relatedId);
        log.setRelatedType(relatedType);
        userExpLogService.addExpLog(log);
        userService.decreaseExp(userId, value);
        refreshUserExpTitle(userId);
    }

    @Override
    public ResponseEntity<ResultFormat> getUserTitleList(Long userId) {

        if (userId == null)
            userId = SecurityUtils.mustGetLoginUserId();
        userValidator.validateUserIdExists(userId);
        return ResultResponse.success(show(titleService.getTitlesByIds(userTitleService.getTitleIdsByUserId(userId))));
    }

    @Override
    public ResponseEntity<ResultFormat> getTitleListWithoutExp() {

        return ResultResponse.success(show(titleService.getAllTitlesExceptExp()));
    }

    @Override
    public ResponseEntity<ResultFormat> getExpTitleList() {

        return ResultResponse.success(show(titleService.getAllExpTitles()));
    }

    @Override
    public ResponseEntity<ResultFormat> getAllTitles() {

        List<ManagedTitleVO> titles = titleService.getAllWithHolders();
        Map<Long, UploadSize> levels = uploadSettings.byLevel();
        for (ManagedTitleVO title : titles) {
            UploadSize size = levels.get(title.getId());
            if (size == null)
                continue;
            title.setImageMb(size.imageMb());
            title.setFileMb(size.fileMb());
            title.setSpaceMb(size.spaceMb());
        }
        return ResultResponse.success(titles);
    }

    private List<TitleVO> show(List<Title> titles) {
        Map<Long, UploadSize> levels = uploadSettings.byLevel();
        return titles.stream().map(title -> TitleConverter.toTitleVO(title, levels.getOrDefault(title.getId(), title.uploadSize()))).toList();
    }

    @Override
    public ResponseEntity<ResultFormat> getTitlePeople(Long titleId, String keyword, Integer currentPage, Integer pageSize) {

        Page<TitlePersonVO> page = new Page<>(currentPage, pageSize);
        List<TitlePersonVO> people = keyword == null || keyword.isBlank()
                ? userTitleMapper.findHolders(page, titleId)
                : userTitleMapper.searchPeople(page, titleId, keyword.trim());
        return ResultResponse.success(new TitlePeoplePageVO(page.getTotal(), people));
    }

    @Override
    public ResponseEntity<ResultFormat> setUserTitle(Long titleId) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        if (titleId != WEAR_NOTHING && !userTitleService.getTitleIdsByUserId(userId).contains(titleId))
            throw new BusinessException(ResultCodeEnum.TITLE_NOT_GRANTED);
        userTitleMapper.wear(userId, titleId);
        return ResultResponse.success(null);
    }

    @Override
    @Transactional
    public ResponseEntity<ResultFormat> updateTitle(UpdateTitleDTO dto) {

        Title title = mustGet(dto.getId());
        String name = dto.getName().trim();
        if (titleService.isNameTaken(name, title.getId()))
            throw new BusinessException(ResultCodeEnum.TITLE_NAME_TAKEN);
        title.setName(name);
        title.setDescription(dto.getDescription() == null ? "" : dto.getDescription().trim());
        // 没填的是 null，更新时会跳过
        title.setIconUrl(dto.getIconUrl());
        title.setEffect(dto.getEffect());

        Integer exp = dto.getConditionValue();
        boolean moved = exp != null && !exp.equals(title.getConditionValue());
        if (moved) {
            // 最低一级是刚注册的人用的，一定是 0；管理员发的称号没有要求可以改
            if (!isLevel(title) && !isAutomatic(title) || title.getConditionValue() == 0 || exp == 0)
                throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
            if (isLevel(title))
                checkLevelFree(exp);
            title.setConditionValue(exp);
        }
        titleService.updateTitle(title);
        AdminNote.about(name);
        // 要求提高了，已经得到的人不收回
        if (moved)
            giveToQualified(title);
        return ResultResponse.success(null);
    }

    @Override
    @Transactional
    public ResponseEntity<ResultFormat> deleteTitle(Long titleId) {

        Title title = mustGet(titleId);
        if (title.getBuildin() == 1)
            throw new BusinessException(ResultCodeEnum.TITLE_BUILTIN);
        userTitleService.deleteUserTitleByTitleId(titleId);
        userTitleMapper.takeOff(titleId, null);
        titleService.delete(titleId);
        AdminNote.about(title.getName());
        return ResultResponse.success(null);
    }

    @Override
    @Transactional
    public ResponseEntity<ResultFormat> grantTitle(Long userId, Long titleId) {

        Title title = mustGet(titleId);
        // 等级看经验，自动徽章看做到多少，都不能直接发
        if (isLevel(title) || isAutomatic(title))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        AdminNote.about(userValidator.validateUserIdExists(userId));
        AdminNote.add("title", title.getName());
        if (userTitleMapper.grant(userId, titleId, LocalDateTime.now()) == 0) {
            AdminNote.skip();
            return ResultResponse.success(null);
        }
        // 一直戴着自己最高等级的人，说明没有特意选过，直接换上新得到的
        Title highest = highestLevel(new HashSet<>(userTitleService.getTitleIdsByUserId(userId)));
        userTitleMapper.wearIfFollowing(userId, highest == null ? null : highest.getId(), titleId);
        eventHandler.notifyNewTitle(userId, titleId);
        return ResultResponse.success(null);
    }

    @Override
    @Transactional
    public ResponseEntity<ResultFormat> revokeTitle(Long userId, Long titleId) {

        Title title = mustGet(titleId);
        if (isLevel(title) || isAutomatic(title))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        AdminNote.about(userValidator.validateUserIdExists(userId));
        AdminNote.add("title", title.getName());
        userTitleService.deleteUserTitle(userId, titleId);
        userTitleMapper.takeOff(titleId, userId);
        // 旧通知不撤掉的话，以后再发同一个称号，对方就收不到通知
        notificationService.withdraw(userId, titleId, EntityTypeEnum.TITLE);
        return ResultResponse.success(null);
    }

    @Override
    @Transactional
    public ResponseEntity<ResultFormat> addTitle(AddTitleDTO addTitleDTO) {
        TitleConditionTypeEnum type = addTitleDTO.getConditionType();
        if (type != null && (!autoBadges.handles(type) || addTitleDTO.getConditionValue() == null))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);

        Title title = TitleConverter.toTitle(addTitleDTO);
        if (titleService.isNameTaken(title.getName(), null))
            throw new BusinessException(ResultCodeEnum.TITLE_NAME_TAKEN);
        if (isLevel(title))
            checkLevelFree(title.getConditionValue());
        titleService.addTitle(title);
        AdminNote.about(title.getName());
        if (isLevel(title) || isAutomatic(title))
            giveToQualified(title);
        return ResultResponse.success(title.getId());
    }

    /** 经验变了以后，看看有没有升级。一次涨过好几级时每一级都给，只通知最高的那个 */
    @Override
    @Transactional
    public void refreshUserExpTitle(Long userId) {

        User user = userService.getUserById(userId);
        if (user == null)
            return;
        Set<Long> owned = new HashSet<>(userTitleService.getTitleIdsByUserId(userId));
        Title before = highestLevel(owned);
        Title gained = null;
        // 从低到高
        for (Title level : titleService.getAllExpTitles()) {
            if (level.getConditionValue() <= user.getExpPoints() && !owned.contains(level.getId())
                    && userTitleMapper.grant(userId, level.getId(), LocalDateTime.now()) > 0)
                gained = level;
        }
        // 补上的是中间漏掉的等级，不用打扰
        if (gained == null || before != null && gained.getConditionValue() < before.getConditionValue())
            return;
        userTitleMapper.wearIfFollowing(userId, before == null ? null : before.getId(), gained.getId());
        eventHandler.notifyNewTitle(userId, gained.getId());
    }

    private static boolean isLevel(Title title) {
        return title.getConditionType() == TitleConditionTypeEnum.EXP;
    }

    private boolean isAutomatic(Title title) {
        return autoBadges.handles(title.getConditionType());
    }

    private Title mustGet(Long titleId) {
        Title title = titleService.getTitleById(titleId);
        if (title == null)
            throw new BusinessException(ResultCodeEnum.TITLE_NOT_EXIST);
        return title;
    }

    private void checkLevelFree(Integer exp) {
        if (titleService.getAllExpTitles().stream().anyMatch(level -> exp.equals(level.getConditionValue())))
            throw new BusinessException(ResultCodeEnum.TITLE_LEVEL_TAKEN);
    }

    private Title highestLevel(Set<Long> owned) {
        return titleService.getAllExpTitles().stream()
                .filter(level -> owned.contains(level.getId()))
                .reduce((lower, higher) -> higher)
                .orElse(null);
    }

    /** 新加一个，或者改了要求：已经够的人马上得到。人可能很多，不逐个通知 */
    private void giveToQualified(Title title) {
        if (isAutomatic(title)) {
            autoBadges.giveToQualified(title);
            return;
        }
        Integer exp = title.getConditionValue();
        userTitleMapper.grantByExp(title.getId(), exp, LocalDateTime.now());
        Long below = null;
        Integer next = null;
        for (Title level : titleService.getAllExpTitles()) {
            if (level.getConditionValue() < exp)
                below = level.getId();
            else if (level.getConditionValue() > exp && next == null)
                next = level.getConditionValue();
        }
        userTitleMapper.wearByExp(title.getId(), below, exp, next);
    }
}
