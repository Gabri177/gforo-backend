package com.yugao.service.data.post.impl;

import java.time.Duration;
import com.yugao.util.concurrent.Remembered;
import java.util.Collection;
import java.util.Date;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.post.DiscussPostMapper;
import com.yugao.service.data.post.DiscussPostService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;


@Service
public class DiscussPostServiceImpl implements DiscussPostService {

    @Autowired
    private DiscussPostMapper discussPostMapper;
    private final Remembered<List<Long>, Long> feedCount = new Remembered<>(Duration.ofSeconds(5));

    @Override
    public List<DiscussPost> getDiscussPosts(Long userId, Long boardId, int current, int limit, int orderMode) {
        LambdaQueryWrapper<DiscussPost> wrapper = new LambdaQueryWrapper<>();
        wrapper.ne(DiscussPost::getStatus, StatusEnum.DELETED);
        wrapper.eq(userId != 0, DiscussPost::getUserId, userId);
        wrapper.eq(boardId != 0, DiscussPost::getBoardId, boardId);
        wrapper.orderByDesc(orderMode == 0, DiscussPost::getCreateTime, DiscussPost::getId); // DiscussPost::getType,
        wrapper.orderByDesc(orderMode == 2, DiscussPost::getLastReplyTime, DiscussPost::getId);
        wrapper.orderByDesc(orderMode == 1, DiscussPost::getType, DiscussPost::getScore, DiscussPost::getCreateTime);
        Page<DiscussPost> page = new Page<>(current, limit, false);
        return discussPostMapper.selectPage(page, wrapper).getRecords();
    }

    @Override
    public List<DiscussPost> getDiscussPostsByIds(List<Long> ids) {

        if(ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }

        LambdaQueryWrapper<DiscussPost> wrapper = new LambdaQueryWrapper<>();
        wrapper.ne(DiscussPost::getStatus, StatusEnum.DELETED);
        wrapper.in(DiscussPost::getId, ids);
        return discussPostMapper.selectList(wrapper);
    }

    private LambdaQueryWrapper<DiscussPost> visibleInBoards(List<Long> boardIds) {
        LambdaQueryWrapper<DiscussPost> wrapper = new LambdaQueryWrapper<>();
        wrapper.ne(DiscussPost::getStatus, StatusEnum.DELETED);
        wrapper.in(DiscussPost::getBoardId, boardIds);
        return wrapper;
    }

    @Override
    public List<DiscussPost> listVisiblePostIds(List<Long> boardIds) {
        if (boardIds == null || boardIds.isEmpty())
            return Collections.emptyList();
        LambdaQueryWrapper<DiscussPost> wrapper = visibleInBoards(boardIds);
        wrapper.select(DiscussPost::getId, DiscussPost::getCreateTime);
        return discussPostMapper.selectList(wrapper);
    }

    @Override
    public List<DiscussPost> getFeedPosts(List<Long> boardIds, int current, int limit, boolean byReply) {
        if (boardIds == null || boardIds.isEmpty())
            return Collections.emptyList();
        LambdaQueryWrapper<DiscussPost> wrapper = visibleInBoards(boardIds);
        wrapper.orderByDesc(byReply ? DiscussPost::getLastReplyTime : DiscussPost::getCreateTime, DiscussPost::getId);
        return discussPostMapper.selectPage(new Page<>(current, limit, false), wrapper).getRecords();
    }

    @Override
    public Long countFeedPosts(List<Long> boardIds) {
        if (boardIds == null || boardIds.isEmpty())
            return 0L;
        // 只用来算有几页，差几篇没关系；每次都数一遍，帖子多了会很慢
        return feedCount.get(boardIds, () -> discussPostMapper.selectCount(visibleInBoards(boardIds)));
    }



    @Override
    public Long getDiscussPostRows(Long userId, Long boardId) {
        LambdaQueryWrapper<DiscussPost> wrapper = new LambdaQueryWrapper<>();
        wrapper.ne(DiscussPost::getStatus, StatusEnum.DELETED);
        if (userId != 0)
            wrapper.eq(DiscussPost::getUserId, userId);
        if (boardId != 0)
            wrapper.eq(DiscussPost::getBoardId, boardId);
        return discussPostMapper.selectCount(wrapper);
    }


    @Override
    public List<Long> getDiscussPostIdsByBoardId(Long boardId) {
        LambdaQueryWrapper<DiscussPost> wrapper = new LambdaQueryWrapper<>();
        wrapper.ne(DiscussPost::getStatus, StatusEnum.DELETED);
        wrapper.eq(DiscussPost::getBoardId, boardId);
        wrapper.select(DiscussPost::getId);
        return discussPostMapper.selectList(wrapper).stream()
                .map(DiscussPost::getId)
                .toList();
    }

    @Override
    public DiscussPost getLatestDiscussPostByBoardId(Long boardId) {
        LambdaQueryWrapper<DiscussPost> wrapper = new LambdaQueryWrapper<>();
        wrapper.ne(DiscussPost::getStatus, StatusEnum.DELETED);
        wrapper.eq(DiscussPost::getBoardId, boardId);
        wrapper.orderByDesc(DiscussPost::getCreateTime);
        wrapper.last("LIMIT 1");
        return discussPostMapper.selectOne(wrapper);
    }


    @Override
    public int addDiscussPost(DiscussPost discussPost) {

        return discussPostMapper.insert(discussPost);
    }

    @Override
    public DiscussPost getDiscussPostById(Long id) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.ne(DiscussPost::getStatus, StatusEnum.DELETED);
        wrapper.eq(DiscussPost::getId, id);
        return discussPostMapper.selectOne(wrapper);
    }

    @Override
    public int updateType(Long id, int type) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(DiscussPost::getId, id).set(DiscussPost::getType, type);
        return discussPostMapper.update(null, wrapper);
    }

    @Override
    public int updateStatus(Long id, StatusEnum status) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(DiscussPost::getId, id).set(DiscussPost::getStatus, status);
        return discussPostMapper.update(null, wrapper);
    }

    @Override
    public int updateScore(Long id, double score) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(DiscussPost::getId, id).set(DiscussPost::getScore, score);
        return discussPostMapper.update(null, wrapper);
    }

    private static LambdaQueryWrapper<DiscussPost> postsOf(Long userId, Collection<Long> without) {
        return new LambdaQueryWrapper<DiscussPost>().ne(DiscussPost::getStatus, StatusEnum.DELETED).eq(DiscussPost::getUserId, userId)
                .notIn(!without.isEmpty(), DiscussPost::getBoardId, without);
    }

    @Override
    public List<DiscussPost> getPostsOf(Long userId, Collection<Long> without, int page, int size) {
        return discussPostMapper.selectPage(new Page<>(page, size, false), postsOf(userId, without).orderByDesc(DiscussPost::getCreateTime, DiscussPost::getId)).getRecords();
    }

    @Override
    public long countPostsOf(Long userId, Collection<Long> without) {
        return discussPostMapper.selectCount(postsOf(userId, without));
    }

    @Override
    public long countAllInBoard(Long boardId) {
        return discussPostMapper.selectCount(new LambdaQueryWrapper<DiscussPost>().eq(DiscussPost::getBoardId, boardId));
    }

    @Override
    public Boolean deleteDiscussPost(Long id) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(DiscussPost::getId, id).ne(DiscussPost::getStatus, StatusEnum.DELETED)
                .set(DiscussPost::getStatus, StatusEnum.DELETED);
        return discussPostMapper.update(null, wrapper) > 0;
    }

    @Override
    public boolean deleteByAdmin(Long id, Long adminId) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(DiscussPost::getId, id).ne(DiscussPost::getStatus, StatusEnum.DELETED)
                .set(DiscussPost::getStatus, StatusEnum.DELETED)
                .set(DiscussPost::getDeleteTime, new Date()).set(DiscussPost::getDeleteBy, adminId);
        return discussPostMapper.update(null, wrapper) > 0;
    }

    @Override
    public boolean restore(Long id) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(DiscussPost::getId, id).isNotNull(DiscussPost::getDeleteTime)
                .set(DiscussPost::getStatus, StatusEnum.NORMAL)
                .set(DiscussPost::getDeleteTime, null).set(DiscussPost::getDeleteBy, null);
        return discussPostMapper.update(null, wrapper) > 0;
    }

    @Override
    public void setLocked(Long id, boolean locked) {
        LambdaUpdateWrapper<DiscussPost> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(DiscussPost::getId, id).set(DiscussPost::getLocked, locked);
        discussPostMapper.update(null, wrapper);
    }

    @Override
    public Boolean updateDiscussPost(DiscussPost discussPost) {
        return discussPostMapper.updateById(discussPost) > 0;
    }

    @Override
    public Long getDiscussPostCount() {

        return discussPostMapper.selectCount(null);
    }

    @Override
    public Integer getTodayDiscussPostCount() {

        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        LocalDateTime now = LocalDateTime.now();
        return Math.toIntExact(discussPostMapper.selectCount(
                new LambdaQueryWrapper<DiscussPost>()
                        .between(DiscussPost::getCreateTime, todayStart, now)
//                        .ne(DiscussPost::getStatus, StatusEnum.DELETED)
        ));
    }

    @Override
    public Double getMonthGrowthRate() {

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime firstDayOfThisMonth = now.withDayOfMonth(1).toLocalDate().atStartOfDay();
        LocalDateTime firstDayOfLastMonth = firstDayOfThisMonth.minusMonths(1);

        Long thisMonthCount = discussPostMapper.selectCount(
                new LambdaQueryWrapper<DiscussPost>()
                        .between(DiscussPost::getCreateTime,
                        firstDayOfThisMonth, now)
//                        .ne(DiscussPost::getStatus, StatusEnum.DELETED)
        );

        Long lastMonthCount = discussPostMapper.selectCount(
                new LambdaQueryWrapper<DiscussPost>()
                        .between(DiscussPost::getCreateTime,
                        firstDayOfLastMonth, firstDayOfThisMonth)
//                        .ne(DiscussPost::getStatus, StatusEnum.DELETED)
        );

        double growthRate = 0.0;
        if (lastMonthCount != 0) {
            growthRate = (double) (thisMonthCount - lastMonthCount) / lastMonthCount * 100;
        }
        return Math.round(growthRate * 100.0) / 100.0;
    }

    @Override
    public Integer selectCountByCreateTime(LocalDateTime startTime, LocalDateTime endTime) {

        return discussPostMapper.selectCountByCreateTime(startTime, endTime);
    }

}
