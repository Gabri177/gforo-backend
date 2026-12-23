package com.yugao.service.business.community;

import com.yugao.converter.UserConverter;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.limiter.ActionLimiter;
import com.yugao.service.validator.UserValidator;
import com.yugao.vo.post.CurrentPageVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 拉黑、关注和收藏。 */
@Service
@RequiredArgsConstructor
public class SocialService {

    private final CommunityMapper mapper;
    private final UserValidator userValidator;
    private final UserService userService;
    private final DiscussPostService discussPostService;
    private final NotificationService notificationService;
    private final ActionLimiter limiter;
    private final VOBuilder voBuilder;

    public record People(List<SimpleUserVO> users, long totalRows) {}

    public record FollowState(boolean following, boolean blocked, long followingCount, long followerCount) {}

    /** 按给的顺序返回，注销了的跳过。 */
    private List<SimpleUserVO> load(List<Long> ids) {
        if (ids.isEmpty())
            return List.of();
        Map<Long, SimpleUserVO> users = userService.getUsersByIds(ids).stream().map(UserConverter::toSimpleVO)
                .collect(Collectors.toMap(SimpleUserVO::getId, Function.identity()));
        return ids.stream().map(users::get).filter(Objects::nonNull).toList();
    }

    private void checkOther(Long me, Long other) {
        if (me.equals(other))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        userValidator.validateUserIdExists(other);
    }

    // —— 拉黑
    public List<SimpleUserVO> blocked(Long me) {
        return load(mapper.blockedIds(me));
    }

    public List<Long> blockedIds(Long me) {
        return mapper.blockedIds(me);
    }

    @Transactional
    public void block(Long me, Long other) {
        checkOther(me, other);
        mapper.block(me, other);
        // 拉黑后互相都不再关注
        mapper.unfollow(me, other);
        mapper.unfollow(other, me);
    }

    public void unblock(Long me, Long other) {
        mapper.unblock(me, other);
    }

    // —— 关注
    public FollowState state(Long me, Long other) {
        return new FollowState(me != null && mapper.isFollowing(me, other), me != null && mapper.hasBlocked(me, other),
                mapper.countFollowing(other), mapper.countFollowers(other));
    }

    @Transactional
    public void follow(Long me, Long other) {
        checkOther(me, other);
        if (mapper.hasBlocked(other, me))
            throw new BusinessException(ResultCodeEnum.BLOCKED);
        if (mapper.hasBlocked(me, other))
            throw new BusinessException(ResultCodeEnum.BLOCKED_BY_ME);
        limiter.check("follow", me, 30, Duration.ofMinutes(10));
        if (mapper.follow(me, other) == 0)
            return;
        // 取消了又关注，不再通知一次
        if (notificationService.get(me, other, me, EntityTypeEnum.NULL, NotificationTypeEnum.FOLLOW) != null)
            return;
        Notification not = new Notification();
        not.setSenderId(me);
        not.setTargetId(other);
        not.setType(NotificationTypeEnum.FOLLOW);
        not.setEntityType(EntityTypeEnum.NULL);
        not.setEntityId(me);
        not.setStatus(StatusEnum.NORMAL);
        notificationService.addNotification(not);
    }

    public void unfollow(Long me, Long other) {
        mapper.unfollow(me, other);
    }

    public People following(Long user, int page, int size) {
        return new People(load(mapper.following(user, (page - 1) * size, size)), mapper.countFollowing(user));
    }

    public People followers(Long user, int page, int size) {
        return new People(load(mapper.followers(user, (page - 1) * size, size)), mapper.countFollowers(user));
    }

    // —— 收藏
    public void favorite(Long me, Long postId) {
        if (discussPostService.getDiscussPostById(postId) == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        mapper.favorite(me, postId);
    }

    public void unfavorite(Long me, Long postId) {
        mapper.unfavorite(me, postId);
    }

    private CurrentPageVO posts(List<Long> ids, long total, int page, int size) {
        Map<Long, DiscussPost> posts = discussPostService.getDiscussPostsByIds(ids).stream()
                .collect(Collectors.toMap(DiscussPost::getId, Function.identity()));
        CurrentPageVO vo = new CurrentPageVO();
        vo.setTotalRows(total);
        vo.setCurrentPage(page);
        vo.setLimit(size);
        vo.setDiscussPosts(voBuilder.buildCurrentPageItemVOList(ids.stream().map(posts::get).filter(Objects::nonNull).toList()));
        return vo;
    }

    public CurrentPageVO favorites(Long me, int page, int size) {
        return posts(mapper.favoriteIds(me, (page - 1) * size, size), mapper.countFavorites(me), page, size);
    }

    /** 关注的人发的帖子。 */
    public CurrentPageVO followedPosts(Long me, int page, int size) {
        return posts(mapper.followedPostIds(me, (page - 1) * size, size), mapper.countFollowedPosts(me), page, size);
    }
}
