package com.yugao.service.business.user.impl;

import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.mapper.user.GoogleAccountMapper;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.constants.EventTypes;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.converter.CommentConverter;
import com.yugao.converter.PostConverter;
import com.yugao.converter.TitleConverter;
import com.yugao.converter.UserConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.dto.auth.ActiveAccountDTO;
import com.yugao.dto.user.UserChangePasswordDTO;
import com.yugao.dto.user.UserChangeUsernameDTO;
import com.yugao.dto.user.UserInfoUpdateDTO;
import com.yugao.dto.auth.UserVerifyEmailDTO;
import com.yugao.exception.BusinessException;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.builder.EmailBuilder;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.captcha.CaptchaService;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.business.user.UserBusinessService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.title.TitleService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.business.session.SessionService;
import com.yugao.service.handler.TokenHandler;
import com.yugao.service.handler.UserHandler;
import com.yugao.service.limiter.Limits;
import com.yugao.service.validator.CaptchaValidator;
import com.yugao.service.validator.UserValidator;
import com.yugao.util.security.PasswordUtil;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.post.CurrentPageItemVO;
import com.yugao.vo.post.CurrentPageVO;
import com.yugao.vo.post.SimpleDiscussPostVO;
import com.yugao.vo.user.SimpleUserVO;
import com.yugao.vo.user.UserCommentsItemVO;
import com.yugao.vo.user.UserCommentsVO;
import com.yugao.vo.user.UserInfoVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserBusinessServiceImpl implements UserBusinessService {

    private final ContentGuard contentGuard;
    private final MuteService muteService;
    private final UserService userService;
    private final UserValidator userValidator;
    private final Limits limits;
    private final EmailBuilder emailBuilder;
    private final DiscussPostService discussPostService;
    private final CommentService commentService;
    private final CaptchaValidator captchaValidator;
    private final CaptchaService captchaService;
    private final VOBuilder voBuilder;
    private final Anonymity anonymity;
    private final LikeService likeService;
    private final UserHandler userHandler;
    private final TokenHandler tokenHandler;
    private final SessionService sessionService;
    private final EventHandler eventHandler;
    private final TitleService titleService;
    private final GoogleAccountMapper googleAccounts;
    private final AccessTokens accessTokens;


    /** 他能用哪些办法登录，只给本人看。 */
    private UserInfoVO withSignIn(UserInfoVO vo, User user) {
        vo.setHasPassword(user.getPassword() != null);
        vo.setGoogleEmail(googleAccounts.emailOf(user.getId()));
        vo.setMute(muteService.current(user.getId()));
        return vo;
    }

    @Override
    public ResponseEntity<ResultFormat> getUserInfo(Long userId) {


        Long curUserId = SecurityUtils.mustGetLoginUserId();
        if (userId != null && !userId.equals(curUserId))
            curUserId = userId;


        User userDomain = userValidator.validateUserIdExists(curUserId);

        UserInfoVO userInfoVO;
        if (SecurityUtils.mustGetLoginUserId().equals(userId) || userId == null)
            userInfoVO = withSignIn(UserConverter.toUserInfoVO(userDomain, false), userDomain);
        else
            userInfoVO = UserConverter.toUserInfoVO(userDomain, true);
        userInfoVO.setPostCount(anonymity.openPosts(curUserId));
        userInfoVO.setCommentCount(anonymity.openReplies(curUserId));
        userInfoVO.setAccessControl(voBuilder.buildAccessControlVO(curUserId));
        userInfoVO.setGetLikeCount(likeService.countUserGetLikes(curUserId));
        userInfoVO.setTitle(TitleConverter.toSimpleTitleVO(titleService.findTitleByUserId(curUserId)));
        return ResultResponse.success(userInfoVO);
    }

    @Override
    public ResponseEntity<ResultFormat> changePassword(UserChangePasswordDTO userChangePasswordDTO) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        // 有没有密码要看数据库里的，缓存可能慢几分钟
        User userDomain = userService.getUserById(userId);
        userValidator.validatePasswordChange(userDomain, userChangePasswordDTO);
        String newRawPassword = userChangePasswordDTO.getNewPassword();
        if (!userService.updatePassword(userId, PasswordUtil.encode(newRawPassword)))
            throw new BusinessException(ResultCodeEnum.USER_PASSWORD_UPDATE_ERROR);
        // 更新缓存
        userHandler.updateUserCache(userId);
        // 改密码常常是因为怕别人登录了，手上这台留着，别处都要重新登录，令牌也全部作废
        sessionService.removeOtherDevices(userId, SecurityUtils.mustGetLoginUser().getDeviceId());
        accessTokens.revokeAll(userId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> updateUserInfo(UserInfoUpdateDTO userInfoUpdateDTO) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        User userDomain = userValidator.validateUserIdExists(userId);
        muteService.check(userId);
        contentGuard.words(userInfoUpdateDTO.getNickname(), userInfoUpdateDTO.getBio());
        if(!userService.updateUserProfile(userDomain.getId(), userInfoUpdateDTO))
            throw new BusinessException(ResultCodeEnum.USER_PROFILE_UPDATE_ERROR);
        // 更新缓存
        userHandler.updateUserCache(userId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> sendVerifyEmail(UserVerifyEmailDTO userVerifyEmailDTO) {

        Long currentUserId = SecurityUtils.mustGetLoginUserId();
        userValidator.validateEmailChangeInterval(currentUserId);
        limits.mail(userVerifyEmailDTO.getEmail());
        User user = userService.getUserByEmail(userVerifyEmailDTO.getEmail());
        if (user != null)
            throw new BusinessException(ResultCodeEnum.EMAIL_ALERADY_REGISTERED);
        String code = captchaService.generateSixDigitCaptcha(
                RedisKeyConstants.CHANGE_EMAIL,
                userVerifyEmailDTO.getEmail());
        EmailBuilder.Mail mail = emailBuilder.changeEmail(code);
        // 放到后台去发，不用等
        eventHandler.sendHtmlEmail(
                userVerifyEmailDTO.getEmail(),
                mail.subject(),
                mail.html(),
                EventTypes.CHANGE_EMAIL
        );

        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> verifyEmail(ActiveAccountDTO activeAccountDTO) {

        Long currentUserId = SecurityUtils.mustGetLoginUserId();
        captchaValidator.validateSixDigitCaptcha(
                RedisKeyConstants.CHANGE_EMAIL,
                activeAccountDTO.getEmail(),
                activeAccountDTO.getSixDigitCaptcha());
        userValidator.validateUserIdExists(currentUserId);
        if (!userService.updateEmail(currentUserId, activeAccountDTO.getEmail()))
            throw new BusinessException(ResultCodeEnum.USER_EMAIL_UPDATE_ERROR);
        // 更新缓存
        userHandler.updateUserCache(currentUserId);

        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> changeUsername(UserChangeUsernameDTO userChangeUsernameDTO) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        userValidator.validateUsernameChangeInterval(userId);
        muteService.check(userId);
        contentGuard.words(userChangeUsernameDTO.getUsername());
        if (!userService.updateUsername(userId, userChangeUsernameDTO.getUsername()))
            throw new BusinessException(ResultCodeEnum.USER_USERNAME_UPDATE_ERROR);
        // 更新缓存
        userHandler.updateUserCache(userId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> getCommentsByUserId(Integer currentPage, Integer pageSize, Boolean isAsc) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        UserCommentsVO userCommentsVO = new UserCommentsVO();
        List<UserCommentsItemVO> userCommentsItemVOs = new ArrayList<>();
        // 所需要的全部评论
        List<Comment> comments = commentService.getCommentListByUserId(
                userId,
                currentPage,
                pageSize,
                isAsc
        );
        // 所需要的所有author id
        Set<Long> authorIds = comments.stream()
                .map(Comment::getUserId)
                .filter(id -> id != 0L)
                .collect(Collectors.toSet());
        Map<Long, User> authorMap = userService.getUsersByIds(authorIds.stream().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        // 所需要的所有target id
        Set<Long> targetIds = comments.stream()
                .map(Comment::getTargetId)
                .filter(id -> id != 0L)
                .collect(Collectors.toSet());
        Map<Long, User> targetUserMap = userService.getUsersByIds(targetIds.stream().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        // 所需要的全部帖子
        Set<Long> postIds = comments.stream()
                .map(Comment::getPostId)
                .collect(Collectors.toSet());
        List<DiscussPost> found = discussPostService.getDiscussPostsByIds(postIds.stream().toList());
        Anonymity.Masks masks = anonymity.ofIds(postIds);
        List<SimpleDiscussPostVO> posts = found.stream()
                .map(PostConverter::toSimpleDiscussPostVO)
                .toList();
        Map<Long, SimpleDiscussPostVO> postMap = posts.stream()
                .collect(Collectors.toMap(SimpleDiscussPostVO::getId, Function.identity()));
        // 组装
        comments.forEach(comment -> {
            UserCommentsItemVO userCommentsItemVO = new UserCommentsItemVO();
            SimpleDiscussPostVO postInfo = postMap.get(comment.getPostId());
            if (postInfo == null)
                postInfo = PostConverter.toSimpleDiscussPostVO(DiscussPost.createGhostDiscusspost());
            userCommentsItemVO.setPostInfo(postInfo);
            SimpleUserVO targetUserInfo = null;
            if (targetUserMap.get(comment.getTargetId()) != null)
                targetUserInfo = masks.show(comment.getPostId(), comment.getTargetId(), targetUserMap.get(comment.getTargetId()));
            userCommentsItemVO.setCommentInfo(
                    CommentConverter.toCommentVO(
                            comment,
                            targetUserInfo,
                            masks.show(comment.getPostId(), comment.getUserId(), authorMap.get(comment.getUserId())),
                            likeService.countLikeComment(comment.getId()),
                            likeService.checkLikeComment(comment.getId())
                    )
            );
            userCommentsItemVOs.add(userCommentsItemVO);
        });
        userCommentsVO.setCommentsList(userCommentsItemVOs);
        userCommentsVO.setCurrentPage(currentPage);
        userCommentsVO.setPageSize(pageSize);
        userCommentsVO.setTotalRows(commentService.getCommentCountByUserId(userId));
        return ResultResponse.success(userCommentsVO);
    }

    @Override
    public ResponseEntity<ResultFormat> getPostsByUserId(Long userId, Integer currentPage, Integer pageSize, Boolean isAsc) {

        User tarUser = userHandler.getUser(userId);
        if (tarUser == null)
            userId = SecurityUtils.mustGetLoginUserId();

        // 在匿名板块发的，只有自己看得到
        Set<Long> hidden = userId.equals(SecurityUtils.getLoginUserId()) ? Set.of() : anonymity.boards();
        Long totalRows = discussPostService.countPostsOf(userId, hidden);
        List<CurrentPageItemVO> discussPostListVOList = voBuilder.buildCurrentPageItemVOList(discussPostService.getPostsOf(userId, hidden, currentPage, pageSize));
        CurrentPageVO currentPageVO = new CurrentPageVO();
        // 封装分页信息和数据
        currentPageVO.setTotalRows(totalRows);
        currentPageVO.setCurrentPage(currentPage);
        currentPageVO.setLimit(pageSize);
        currentPageVO.setDiscussPosts(discussPostListVOList);
        return ResultResponse.success(currentPageVO);
    }

    @Override
    public ResponseEntity<ResultFormat> logout(String deviceId) {

        Long userId = SecurityUtils.mustGetLoginUserId();
//        Boolean isLogout = userTokenService.deleteUserTokenByUserId(userId);
        tokenHandler.forceLogout(userId, deviceId);
        return ResultResponse.success(null);
    }
}
