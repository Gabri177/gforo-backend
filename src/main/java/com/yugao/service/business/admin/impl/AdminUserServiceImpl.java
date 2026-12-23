package com.yugao.service.business.admin.impl;

import com.yugao.service.business.session.SessionService;
import com.yugao.domain.user.User;
import com.yugao.dto.admin.ForceChangePasswordDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.admin.AdminUserService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.service.handler.UserHandler;
import com.yugao.service.validator.UserValidator;
import com.yugao.util.security.PasswordUtil;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.admin.DetailUserInfoPageVO;
import com.yugao.vo.admin.DetailedUserInfoVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminUserServiceImpl implements AdminUserService {

    private final UserService userService;
    private final UserValidator userValidator;
    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final VOBuilder voBuilder;
    private final PermissionHandler permissionHandler;
    private final UserHandler userHandler;
    private final SessionService sessionService;

    /** 只能管身份比自己低的人，否则管理员可以改站长的密码 */
    private void checkRank(Long userId) {
        userValidator.validateUserIdExists(userId);
        if (permissionHandler.getUserRoleLevel(userId) <= SecurityUtils.getUserLevel())
            throw new BusinessException(ResultCodeEnum.ROLE_LEVEL_NOT_ENOUGH);
    }


    @Override
    public ResponseEntity<ResultFormat>getUserInfo(Integer currentPage, Integer pageSize, Boolean isAsc) {

        Long currentId = SecurityUtils.mustGetLoginUserId();
        Integer roleLevel = permissionHandler.getUserRoleLevel(currentId);
        DetailUserInfoPageVO detailUserInfoPageVO = new DetailUserInfoPageVO();
        List<DetailedUserInfoVO> detailedUserInfoVOS =
                userService.getUsers(currentId, currentPage, pageSize, roleLevel)
                        .stream()
                        .map((item) -> {
                            DetailedUserInfoVO detailedUserInfoVO = new DetailedUserInfoVO();
                            BeanUtils.copyProperties(item, detailedUserInfoVO);
                            detailedUserInfoVO.setPostCount(discussPostService.getDiscussPostRows(item.getId(), 0L));
                            detailedUserInfoVO.setCommentCount(commentService.getCommentCountByUserId(item.getId()));
                            detailedUserInfoVO.setAccessControl(voBuilder.buildAccessControlVO(item.getId()));
                            return detailedUserInfoVO;
                        })
                        .toList();
        detailUserInfoPageVO.setCurrentPage(currentPage);
        detailUserInfoPageVO.setLimit(pageSize);
        detailUserInfoPageVO.setTotalRows(userService.getUserCountWithLowerLevel(currentId, roleLevel));
        detailUserInfoPageVO.setUserInfoList(detailedUserInfoVOS);
        return ResultResponse.success(detailUserInfoPageVO);
    }

    @Override
    public ResponseEntity<ResultFormat> getUserList(Integer currentPage, Integer pageSize, Boolean isAsc, String username) {
        Long currentId = SecurityUtils.mustGetLoginUserId();
        Integer roleLevel = permissionHandler.getUserRoleLevel(currentId);
        DetailUserInfoPageVO detailUserInfoPageVO = new DetailUserInfoPageVO();
        List<DetailedUserInfoVO> detailedUserInfoVOS =
                userService.getUsers(currentId, username, currentPage, pageSize, roleLevel)
                        .stream()
                        .map((item) -> {
                            DetailedUserInfoVO detailedUserInfoVO = new DetailedUserInfoVO();
                            BeanUtils.copyProperties(item, detailedUserInfoVO);
                            detailedUserInfoVO.setPostCount(discussPostService.getDiscussPostRows(item.getId(), 0L));
                            detailedUserInfoVO.setCommentCount(commentService.getCommentCountByUserId(item.getId()));
                            detailedUserInfoVO.setAccessControl(voBuilder.buildAccessControlVO(item.getId()));
                            return detailedUserInfoVO;
                        })
                        .toList();
        System.out.println("users = " + detailedUserInfoVOS.stream().map(DetailedUserInfoVO::getId).toList());
        detailUserInfoPageVO.setCurrentPage(currentPage);
        detailUserInfoPageVO.setLimit(pageSize);
        detailUserInfoPageVO.setTotalRows(userService.getUserCountWithLowerLevel(currentId, roleLevel, username));
        detailUserInfoPageVO.setUserInfoList(detailedUserInfoVOS);

        return ResultResponse.success(detailUserInfoPageVO);
    }

    @Override
    public ResponseEntity<ResultFormat> changePassword(Long userId, ForceChangePasswordDTO forceChangePasswordDTO) {

        checkRank(userId);
        String newRawPassword = forceChangePasswordDTO.getNewPassword();
        if (!userService.updatePassword(userId, PasswordUtil.encode(newRawPassword)))
            throw new BusinessException(ResultCodeEnum.USER_PASSWORD_UPDATE_ERROR);
        userHandler.updateUserCache(userId);
        sessionService.removeAllSessions(userId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> activateUser(Long userId) {

        checkRank(userId);
        userService.updateStatus(userId, StatusEnum.NORMAL);
        userHandler.updateUserCache(userId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> disableUser(Long userId) {

        checkRank(userId);
        userService.updateStatus(userId, StatusEnum.DISABLED);
        userHandler.updateUserCache(userId);
        // 不退出登录的话，已经登录的设备还能一直用
        sessionService.removeAllSessions(userId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> deleteUser(Long userId) {

        checkRank(userId);
        userService.updateStatus(userId, StatusEnum.DELETED);
        userHandler.updateUserCache(userId);
        // 不退出登录的话，已经登录的设备还能一直用
        sessionService.removeAllSessions(userId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> logout(Long userId) {
        checkRank(userId);
        sessionService.removeAllSessions(userId);
        return ResultResponse.success(null);
    }
}
