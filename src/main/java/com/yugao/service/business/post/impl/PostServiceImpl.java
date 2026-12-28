package com.yugao.service.business.post.impl;

import com.yugao.service.business.egg.FloorEggs;
import com.yugao.service.business.post.Capsules;
import com.yugao.service.business.like.LikeRanking;
import com.yugao.service.business.search.PostSearch;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.service.business.play.Plays;
import com.yugao.service.business.post.PostPublisher;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.service.business.moderation.MuteService;
import java.util.stream.Stream;
import com.yugao.vo.post.PostDetailVO;
import com.yugao.vo.comment.CommentVO;
import com.yugao.service.business.post.PollService;
import com.yugao.service.business.community.ReplyNotifier;
import com.yugao.service.business.community.TopicService;
import com.yugao.service.business.community.Topics;
import com.yugao.service.business.community.Mentions;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.limiter.Limits;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.domain.user.User;
import com.yugao.converter.UserConverter;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.domain.board.Board;
import com.yugao.domain.post.DiscussPost;
import com.yugao.dto.comment.CommonContentDTO;
import com.yugao.dto.post.NewDiscussPostDTO;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.security.LoginUser;
import com.yugao.service.base.RedisService;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.business.post.PostService;
import com.yugao.service.data.permission.BoardPosterService;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PostCards;
import com.yugao.service.handler.PostHandler;
import com.yugao.service.handler.PostStream;
import com.yugao.service.handler.VisitStatisticsHandler;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.post.CurrentPageItemVO;
import com.yugao.vo.post.CurrentPageVO;
import com.yugao.vo.post.PostPageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
public class PostServiceImpl implements PostService {

    private final PostHandler postHandler;
    private final FloorEggs floorEggs;
    private final CommentService commentService;
    private final DiscussPostService discussPostService;
    private final BoardService boardService;
    private final VOBuilder VOBuilder;
    private final VisitStatisticsHandler visitStatisticsHandler;
    private final BoardPosterService boardPosterService;
    private final EventHandler eventHandler;
    private final BrickReward brickReward;
    private final PostSearch postSearch;
    private final LikeRanking likeRanking;
    private final LikeService likeService;
    private final RedisService redisService;
    private final PostStream postStream;
    private final PollService pollService;
    private final ContentGuard contentGuard;
    private final MuteService muteService;
    private final Limits limits;
    private final ReplyNotifier replyNotifier;
    private final Mentions mentions;
    private final CommunityMapper communityMapper;
    private final PostCards postCards;
    private final TopicService topicService;
    private final PostPublisher publisher;
    private final Capsules capsules;
    private final Plays plays;
    private final AutoBadges autoBadges;

    /** 一次最多取这么多个，一页里引用不到这么多 */
    private static final int MAX_CARDS = 50;

    @Override
    public ResponseEntity<ResultFormat> getPostDetail(Long postId, Long currentPage, Integer pageSize, Boolean isAsc, Boolean onlyAuthor) {

        visitStatisticsHandler.recordVisit(SecurityUtils.getLoginUserId());
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        int size = Math.min(Math.max(pageSize, 1), 100);
        PostHandler.Thread thread = postHandler.load(post, Math.max(currentPage, 1), size, isAsc, onlyAuthor);
        PostPageVO postPageVO = new PostPageVO();
        postPageVO.setOriginalPost(thread.original());
        postPageVO.setReplies(thread.floors());
        fillExtras(postPageVO, postId);
        postPageVO.setCurrentPage(currentPage);
        postPageVO.setTotalRows(onlyAuthor ? commentService.countFloorsOf(postId, post.getUserId()) : commentService.getCommentCountByPostId(postId));
        postPageVO.setLimit(size);

        return ResultResponse.success(postPageVO);
    }

    @Override
    public ResponseEntity<ResultFormat> getPostsByIds(List<Long> ids) {

        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().limit(MAX_CARDS).toList();
        Map<Long, CurrentPageItemVO> cards = postCards.of(wanted);
        return ResultResponse.success(wanted.stream().map(cards::get).filter(Objects::nonNull).toList());
    }

    @Override
    public ResponseEntity<ResultFormat> publishPost(NewDiscussPostDTO newDiscussPostDTO) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        muteService.check(userId);
        publisher.check(newDiscussPostDTO, userId);
        String text = newDiscussPostDTO.getTitle() + "\n" + newDiscussPostDTO.getContent();
        limits.post(userId, text);
        DiscussPost newDiscussPost;
        try {
            if (newDiscussPostDTO.getOpenTime() != null)
                return ResultResponse.success(capsules.bury(newDiscussPostDTO, userId));
            newDiscussPost = publisher.publish(newDiscussPostDTO, userId, null);
        } catch (RuntimeException e) {
            limits.forgetPost(userId, text);
            throw e;
        }
        // 返回新帖 ID，前端发帖后直接跳转
        return ResultResponse.success(newDiscussPost.getId());
    }

    @Override
    public ResponseEntity<ResultFormat> deletePost(Long postId) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (!userId.equals(post.getUserId()))
            throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
        if (!discussPostService.deleteDiscussPost(postId))
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        brickReward.postDeleted(postId);
        plays.deleted(post, false);

        // 发送经验变动事件
        eventHandler.handleExpChange(userId,  EntityTypeEnum.POST, postId, -3);
        postStream.deleted(postId);
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> updatePost(CommonContentDTO commonContentDTO) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        DiscussPost post = discussPostService.getDiscussPostById(commonContentDTO.getId());
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (!userId.equals(post.getUserId()))
            throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
        muteService.check(userId);
        contentGuard.words(commonContentDTO.getTitle(), commonContentDTO.getContent());
        String before = post.getContent();
        post.setTitle(commonContentDTO.getTitle());
        post.setContent(commonContentDTO.getContent());
        // 改的时候可能刚好有人回复，这两项不要写回去
        // 只写改了的两样，不然这时候别人刚置顶或删掉的会被盖回去
        DiscussPost change = new DiscussPost();
        change.setId(post.getId());
        change.setTitle(post.getTitle());
        change.setContent(post.getContent());
        discussPostService.updateDiscussPost(change);

        topicService.saved(post);
        replyNotifier.edited(before, post.getContent(), userId, EntityTypeEnum.POST, post.getId());
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> getPosts(Long userId,
                                                 Long boardId,
                                                 Integer currentPage,
                                                 Integer pageSize,
                                                 Integer orderMode) {

        visitStatisticsHandler.recordVisit(SecurityUtils.getLoginUserId());
        // orderMode 0: 按照时间排序 1: 按照热度排序
        // 总帖子数量，用于分页
        Board board = boardService.getBoardById(boardId);
        if (board == null || board.getStatus() != StatusEnum.NORMAL)
            throw new BusinessException(ResultCodeEnum.BOARD_NOT_FOUND);
        Long totalRows = discussPostService.getDiscussPostRows(userId, boardId);

        // 分页查询帖子
        // userId = 0 表示查询所有用户的帖子
        List<DiscussPost> postList = discussPostService.getDiscussPosts(
                userId, boardId, currentPage, pageSize, orderMode);

        return ResultResponse.success(toPageVO(postList, totalRows, currentPage, pageSize));
    }

    private CurrentPageVO toPageVO(List<DiscussPost> posts, Long totalRows, Integer currentPage, Integer pageSize) {
        CurrentPageVO currentPageVO = new CurrentPageVO();
        currentPageVO.setTotalRows(totalRows);
        currentPageVO.setCurrentPage(currentPage);
        currentPageVO.setLimit(pageSize);
        currentPageVO.setDiscussPosts(VOBuilder.buildCurrentPageItemVOList(posts));
        return currentPageVO;
    }

    /** 收藏、投票，还有各层正文里 @ 到的人（一次查完）。 */
    private void fillExtras(PostPageVO page, Long postId) {
        Long me = SecurityUtils.getLoginUserId();
        PostDetailVO original = page.getOriginalPost();
        Boolean favorite = me == null ? null : communityMapper.favoriteOnlyAuthor(me, postId);
        original.setFavorite(favorite != null);
        original.setOnlyAuthor(Boolean.TRUE.equals(favorite));
        original.setPoll(pollService.get(postId, me));
        Map<Long, Integer> eggs = floorEggs.in(postId);
        page.getReplies().forEach(floor -> floor.setEgg(eggs.get(floor.getId())));
        List<PostDetailVO> floors = Stream.concat(Stream.of(original), page.getReplies().stream()).toList();
        List<CommentVO> inner = floors.stream().flatMap(floor -> floor.getReplies().stream()).toList();
        Map<String, User> known = mentions.lookup(Stream.concat(floors.stream().map(PostDetailVO::getContent), inner.stream().map(CommentVO::getContent)).toList());
        if (known.isEmpty())
            return;
        floors.forEach(floor -> floor.setMentions(Mentions.pick(floor.getContent(), known).stream().map(UserConverter::toSimpleVO).toList()));
        inner.forEach(reply -> reply.setMentions(Mentions.pick(reply.getContent(), known).stream().map(UserConverter::toSimpleVO).toList()));
    }

    private List<Long> normalBoardIds() {
        return boardService.getAllBoard(StatusEnum.NORMAL).stream().map(Board::getId).toList();
    }

    // 按给定的id顺序加载帖子，缓存期间被删除的帖子会被跳过
    private List<DiscussPost> loadInOrder(List<Long> ids) {
        Map<Long, DiscussPost> posts = discussPostService.getDiscussPostsByIds(ids).stream()
                .collect(Collectors.toMap(DiscussPost::getId, Function.identity()));
        return ids.stream().map(posts::get).filter(Objects::nonNull).toList();
    }

    @Override
    public ResponseEntity<ResultFormat> getTopLikedPosts(Integer limit) {

        int safeLimit = limit == null ? 10 : Math.min(Math.max(limit, 1), 20);
        List<Long> ids = likeRanking.top(normalBoardIds()).stream().limit(safeLimit).toList();
        return ResultResponse.success(VOBuilder.buildCurrentPageItemVOList(loadInOrder(ids)));
    }

    @Override
    public ResponseEntity<ResultFormat> getFeed(Integer currentPage, Integer pageSize, Integer orderMode) {

        visitStatisticsHandler.recordVisit(SecurityUtils.getLoginUserId());
        int page = Math.max(currentPage, 1);
        int size = Math.min(Math.max(pageSize, 1), 50);

        if (orderMode == 1) {
            List<Long> ranking = likeRanking.top(normalBoardIds());
            List<Long> ids = ranking.stream().skip((long) (page - 1) * size).limit(size).toList();
            return ResultResponse.success(toPageVO(loadInOrder(ids), (long) ranking.size(), page, size));
        }

        List<Long> boardIds = normalBoardIds();
        return ResultResponse.success(toPageVO(
                discussPostService.getFeedPosts(boardIds, page, size, orderMode == 2),
                discussPostService.countFeedPosts(boardIds), page, size));
    }

    @Override
    public ResponseEntity<ResultFormat> changePostType(Long postId, Integer type) {

        LoginUser loginUser = SecurityUtils.getLoginUser();
        DiscussPost post = discussPostService.getDiscussPostById(postId);
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        if (loginUser == null)
            throw new BusinessException(ResultCodeEnum.USER_NOT_LOGIN);
        if (loginUser.hasAuthority("post:change-type:board") &&
                !loginUser.hasAuthority("post:change-type:any")) {
            List<Long> postIds = boardPosterService.getBoardIdsByUserId(loginUser.getId());
            if (!postIds.contains(post.getBoardId()))
                throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        }
        if (type == 0 || type == 1 || type == 2 || type == 3)
            discussPostService.updateType(postId, type);
        else
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        // 设成精华，作者可能就够得到徽章了
        if (type >= 2)
            autoBadges.check(post.getUserId(), TitleConditionTypeEnum.FEATURED);
        AdminNote.about(post);
        AdminNote.add("before", post.getType());
        AdminNote.add("after", type);
        if (type.equals(post.getType()))
            AdminNote.skip();
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> searchPost(String keyword, Integer currentPage, Integer pageSize) {

        // 只搜一个 #话题 时，找用了这个话题的，不看别处有没有这几个字
        String topic = Topics.only(keyword);
        if (topic != null) {
            int page = Math.max(currentPage, 1);
            int size = Math.min(Math.max(pageSize, 1), 50);
            return ResultResponse.success(toPageVO(topicService.posts(topic, page, size), topicService.count(topic).getPosts(), page, size));
        }

        int page = Math.max(currentPage, 1);
        int size = Math.min(Math.max(pageSize, 1), 50);
        PostSearch.Found found = postSearch.search(keyword, normalBoardIds(), page, size);
        return ResultResponse.success(toPageVO(found.posts(), found.total(), page, size));
    }
}
