package com.yugao.service.business.post.impl;

import com.yugao.service.business.brick.BrickReward;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.converter.DiscussPostConverter;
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
import com.yugao.service.business.search.ElasticSearchService;
import com.yugao.service.data.permission.BoardPosterService;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PostHandler;
import com.yugao.service.handler.PostStream;
import com.yugao.service.handler.VisitStatisticsHandler;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.post.CurrentPageVO;
import com.yugao.vo.post.PostPageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
public class PostServiceImpl implements PostService {

    private final PostHandler postHandler;
    private final CommentService commentService;
    private final DiscussPostService discussPostService;
    private final BoardService boardService;
    private final VOBuilder VOBuilder;
    private final VisitStatisticsHandler visitStatisticsHandler;
    private final BoardPosterService boardPosterService;
    private final EventHandler eventHandler;
    private final BrickReward brickReward;
    private final ElasticSearchService elasticSearchService;
    private final LikeService likeService;
    private final RedisService redisService;
    private final PostStream postStream;

    @Override
    public ResponseEntity<ResultFormat> getPostDetail(Long postId, Long currentPage, Integer pageSize, Boolean isAsc) {

        visitStatisticsHandler.recordVisit(SecurityUtils.getLoginUserId());
//        System.out.println("getPostDetail: " + postId + " " + currentPage);
        PostPageVO postPageVO = new PostPageVO();
        postPageVO.setOriginalPost(postHandler.getOriginalPostDetail(postId));
        postPageVO.setReplies(postHandler.getCommentPostDetailList(postId, currentPage, pageSize, isAsc));
        postPageVO.setCurrentPage(currentPage);
        postPageVO.setTotalRows(commentService.getCommentCountByPostId(postId));
        postPageVO.setLimit(pageSize); // 暂时没用 以防万一

        return ResultResponse.success(postPageVO);
    }

    @Override
    public ResponseEntity<ResultFormat> publishPost(NewDiscussPostDTO newDiscussPostDTO) {

        Long userId = SecurityUtils.mustGetLoginUserId();
        if (!boardService.isExistBoard(newDiscussPostDTO.getBoardId()))
            throw new BusinessException(ResultCodeEnum.BOARD_NOT_FOUND);
        DiscussPost newDiscussPost = DiscussPostConverter.toDiscussPost(newDiscussPostDTO, userId);
        discussPostService.addDiscussPost(newDiscussPost);

        // 发送经验变动事件
        eventHandler.handleExpChange(userId, EntityTypeEnum.POST, newDiscussPost.getId(), 3);
        brickReward.posted(newDiscussPost);
        // 异步存储到搜索引擎
        eventHandler.handleSavePost(newDiscussPost);
        // 告诉正在看列表的人
        postStream.created(newDiscussPost);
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
        discussPostService.deleteDiscussPost(postId);
        brickReward.postDeleted(postId);

        // 发送经验变动事件
        eventHandler.handleExpChange(userId,  EntityTypeEnum.POST, postId, -3);
        // 异步删除搜索引擎中的帖子
        eventHandler.handleDeletePost(postId);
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
        post.setTitle(commonContentDTO.getTitle());
        post.setContent(commonContentDTO.getContent());
        discussPostService.updateDiscussPost(post);

        // 异步更新搜索引擎中的帖子
        eventHandler.handleSavePost(post);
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

    private List<Long> normalBoardIds() {
        return boardService.getAllBoard(StatusEnum.NORMAL).stream().map(Board::getId).toList();
    }

    /**
     * 按点赞数排序的帖子id，缓存1分钟
     * 只读取 id、发布时间和点赞数，不加载帖子正文
     */
    private List<Long> likeRanking() {
        String cached = redisService.get(RedisKeyConstants.POST_LIKE_RANKING);
        if (cached != null)
            return cached.isEmpty() ? List.of() : Arrays.stream(cached.split(",")).map(Long::valueOf).toList();

        List<DiscussPost> posts = discussPostService.listVisiblePostIds(normalBoardIds());
        Map<Long, Integer> likes = likeService.countLikePosts(posts.stream().map(DiscussPost::getId).toList());
        List<Long> ranking = posts.stream()
                .sorted(Comparator
                        .comparing((DiscussPost p) -> likes.getOrDefault(p.getId(), 0), Comparator.reverseOrder())
                        .thenComparing(DiscussPost::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(DiscussPost::getId)
                .toList();
        redisService.setTemporarilyByMinutes(
                RedisKeyConstants.POST_LIKE_RANKING,
                ranking.stream().map(String::valueOf).collect(Collectors.joining(",")),
                1);
        return ranking;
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
        List<Long> ids = likeRanking().stream().limit(safeLimit).toList();
        return ResultResponse.success(VOBuilder.buildCurrentPageItemVOList(loadInOrder(ids)));
    }

    @Override
    public ResponseEntity<ResultFormat> getFeed(Integer currentPage, Integer pageSize, Integer orderMode) {

        visitStatisticsHandler.recordVisit(SecurityUtils.getLoginUserId());
        int page = Math.max(currentPage, 1);
        int size = Math.min(Math.max(pageSize, 1), 50);

        if (orderMode == 1) {
            List<Long> ranking = likeRanking();
            List<Long> ids = ranking.stream().skip((long) (page - 1) * size).limit(size).toList();
            return ResultResponse.success(toPageVO(loadInOrder(ids), (long) ranking.size(), page, size));
        }

        List<Long> boardIds = normalBoardIds();
        return ResultResponse.success(toPageVO(
                discussPostService.getFeedPosts(boardIds, page, size),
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
        return ResultResponse.success(null);
    }

    @Override
    public ResponseEntity<ResultFormat> searchPost(String keyword, Integer currentPage, Integer pageSize) {

        // 总帖子数量，用于分页
        Long totalRows = elasticSearchService.countPostByKeyword(keyword);

        // 分页查询帖子
        // userId = 0 表示查询所有用户的帖子
        List<DiscussPost> postList = elasticSearchService.searchPost(keyword, currentPage, pageSize);

        if (totalRows == 0 || postList.isEmpty()) {
            totalRows = discussPostService.countSearchDiscussPosts(keyword);
            postList = discussPostService.searchDiscussPosts(keyword, currentPage, pageSize);
        }

        return ResultResponse.success(toPageVO(postList, totalRows, currentPage, pageSize));
    }
}
