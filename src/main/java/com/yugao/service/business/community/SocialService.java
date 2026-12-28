package com.yugao.service.business.community;

import com.yugao.service.data.board.BoardService;
import com.yugao.converter.UserConverter;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.friend.FriendService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.validator.UserValidator;
import com.yugao.vo.post.CurrentPageVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
    private final VOBuilder voBuilder;
    private final BoardService boardService;
    private final FriendService friendService;

    public record People(List<SimpleUserVO> users, long totalRows) {}

    /**
     * followsMe 是对方关注了我，两边都关注就是好友。friendsOnly 是对方只收好友的私信，我现在写不了。
     * online 是 null 就是不知道，见 FriendService.online。
     */
    public record FollowState(boolean following, boolean blocked, long followingCount, long followerCount,
                              boolean followsMe, boolean friendsOnly, Boolean online) {}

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
        boolean signedIn = me != null, following = signedIn && mapper.isFollowing(me, other), followsMe = signedIn && mapper.isFollowing(other, me);
        return new FollowState(following, signedIn && mapper.hasBlocked(me, other), mapper.countFollowing(other), mapper.countFollowers(other),
                followsMe, signedIn && !(following && followsMe) && !me.equals(other) && friendService.refuses(other, me),
                following && followsMe ? friendService.online(me, other) : null);
    }

    @Transactional
    public void follow(Long me, Long other) {
        checkOther(me, other);
        if (mapper.hasBlocked(other, me))
            throw new BusinessException(ResultCodeEnum.BLOCKED);
        if (mapper.hasBlocked(me, other))
            throw new BusinessException(ResultCodeEnum.BLOCKED_BY_ME);
        if (mapper.follow(me, other) == 0)
            return;
        friendService.followed(me, other);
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

    // —— 关注板块
    public record BoardFollow(boolean following, long followers) {}

    public List<Long> followedBoards(Long me) {
        return mapper.followedBoards(me);
    }

    public BoardFollow boardState(Long me, Long boardId) {
        return new BoardFollow(me != null && mapper.followedBoards(me).contains(boardId), mapper.countBoardFollowers(boardId));
    }

    public BoardFollow followBoard(Long me, Long boardId, boolean follow) {
        if (follow) {
            if (!boardService.isExistBoard(boardId))
                throw new BusinessException(ResultCodeEnum.BOARD_NOT_FOUND);
            mapper.followBoard(me, boardId);
        } else {
            mapper.unfollowBoard(me, boardId);
        }
        return new BoardFollow(follow, mapper.countBoardFollowers(boardId));
    }

    // —— 收藏
    public void favorite(Long me, Long postId, boolean onlyAuthor) {
        if (discussPostService.getDiscussPostById(postId) == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        mapper.favorite(me, postId, onlyAuthor);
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

    /** 关注的人发的，和关注的板块、话题里的帖子。onlyFriends 时只要好友发的。 */
    public CurrentPageVO followedPosts(Long me, boolean onlyFriends, int page, int size) {
        return posts(mapper.followedPostIds(me, onlyFriends, (page - 1) * size, size), mapper.countFollowedPosts(me, onlyFriends), page, size);
    }
}
