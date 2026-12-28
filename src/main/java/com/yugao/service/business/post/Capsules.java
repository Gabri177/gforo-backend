package com.yugao.service.business.post;

import java.time.Instant;
import com.yugao.enums.StatusEnum;
import com.yugao.domain.user.User;
import com.yugao.service.data.user.UserService;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.vo.moderation.MuteVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yugao.domain.board.Board;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.post.PostCapsule;
import com.yugao.dto.post.NewDiscussPostDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.post.PostCapsuleMapper;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.data.board.BoardService;
import com.yugao.util.serialize.SerializeUtil;
import com.yugao.vo.post.CapsuleVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 时间胶囊：现在写好，到选的那天才变成帖子。没到时候，除了自己谁也看不到。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Capsules {

    static final Duration SOONEST = Duration.ofMinutes(10), LATEST = Duration.ofDays(3660);
    static final int MOST = 20;
    /** 出了意外打不开，一直试到这么久以后 */
    private static final Duration GIVE_UP = Duration.ofDays(1);

    private final PostCapsuleMapper mapper;
    private final PostPublisher publisher;
    private final BoardService boardService;
    private final PlayNotifier notifier;
    private final MuteService muteService;
    private final UserService userService;

    /** 里面的内容要先由 {@link PostPublisher#check} 看过。 */
    public CapsuleVO bury(NewDiscussPostDTO dto, Long userId) {
        Date now = new Date();
        long wait = dto.getOpenTime().getTime() - now.getTime();
        if (wait < SOONEST.toMillis() || wait > LATEST.toMillis())
            throw new BusinessException(ResultCodeEnum.CAPSULE_TIME);
        // 玩法有自己的时间和押的砖，封起来以后说不清，所以不能一起用
        if (dto.getPlay() != null)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        if (mapper.selectCount(new LambdaQueryWrapper<PostCapsule>().eq(PostCapsule::getUserId, userId).eq(PostCapsule::getStatus, PostCapsule.BURIED)) >= MOST)
            throw new BusinessException(ResultCodeEnum.CAPSULE_LIMIT);
        PostCapsule capsule = new PostCapsule();
        capsule.setUserId(userId);
        capsule.setBoardId(dto.getBoardId());
        capsule.setTitle(dto.getTitle());
        capsule.setPost(SerializeUtil.toJson(dto));
        capsule.setOpenTime(dto.getOpenTime());
        capsule.setCreateTime(now);
        capsule.setStatus(PostCapsule.BURIED);
        mapper.insert(capsule);
        return show(capsule, boardService.getBoardById(dto.getBoardId()));
    }

    public List<CapsuleVO> of(Long userId) {
        List<PostCapsule> mine = mapper.selectList(new LambdaQueryWrapper<PostCapsule>().select(PostCapsule.class, column -> !"post".equals(column.getColumn()))
                .eq(PostCapsule::getUserId, userId).orderByDesc(PostCapsule::getId).last("LIMIT 100"));
        Map<Long, Board> boards = new HashMap<>();
        return mine.stream().map(capsule -> show(capsule, boards.computeIfAbsent(capsule.getBoardId(), boardService::getBoardById))).toList();
    }

    private static CapsuleVO show(PostCapsule capsule, Board board) {
        // 打开到一半时停电了，也算没打开
        boolean lost = PostCapsule.OPENED.equals(capsule.getStatus()) && capsule.getPostId() == null && capsule.getOpenTime().before(new Date(System.currentTimeMillis() - 600_000));
        return new CapsuleVO(capsule.getId(), capsule.getTitle(), capsule.getBoardId(), board == null ? null : board.getName(),
                capsule.getOpenTime(), capsule.getCreateTime(), lost ? PostCapsule.STUCK : capsule.getStatus(), capsule.getPostId());
    }

    /** 没能打开的，把写的东西还给本人。还埋着的不给看，到时候才有惊喜。 */
    public NewDiscussPostDTO content(Long id, Long userId) {
        PostCapsule capsule = mapper.selectById(id);
        if (capsule == null || !capsule.getUserId().equals(userId) || !PostCapsule.STUCK.equals(show(capsule, null).status()))
            throw new BusinessException(ResultCodeEnum.CAPSULE_NOT_FOUND);
        return SerializeUtil.fromJson(capsule.getPost(), NewDiscussPostDTO.class);
    }

    /** 挖出来扔掉。已经打开的，是帖子，在帖子里删。 */
    public void discard(Long id, Long userId) {
        if (mapper.delete(new LambdaQueryWrapper<PostCapsule>().eq(PostCapsule::getId, id).eq(PostCapsule::getUserId, userId).isNull(PostCapsule::getPostId)) == 0)
            throw new BusinessException(ResultCodeEnum.CAPSULE_NOT_FOUND);
    }

    @Scheduled(initialDelayString = "PT20S", fixedDelayString = "PT1M")
    public void openDue() {
        for (Long id : mapper.due(new Date())) {
            try {
                open(id);
            } catch (RuntimeException e) {
                log.error("Failed to open capsule {}", id, e);
            }
        }
    }

    void open(Long id) {
        PostCapsule capsule = mapper.selectById(id);
        if (capsule == null)
            return;
        // 禁言的人，等禁言结束再打开
        MuteVO mute = muteService.current(capsule.getUserId());
        if (mute != null) {
            mapper.settle(id, PostCapsule.BURIED, null, Date.from(Instant.parse(mute.until())));
            return;
        }
        if (mapper.take(id) == 0)
            return;
        try {
            NewDiscussPostDTO dto = SerializeUtil.fromJson(capsule.getPost(), NewDiscussPostDTO.class);
            User owner = userService.getUserById(capsule.getUserId());
            if (owner == null || owner.getStatus() != StatusEnum.NORMAL)
                throw new BusinessException(ResultCodeEnum.USER_NOT_FOUND);
            publisher.check(dto, capsule.getUserId());
            DiscussPost post = publisher.publish(dto, capsule.getUserId(), capsule.getCreateTime());
            mapper.settle(id, PostCapsule.OPENED, post.getId(), capsule.getOpenTime());
            notifier.send(capsule.getUserId(), capsule.getUserId(), "CAPSULE_OPENED", Map.of("title", capsule.getTitle()), post.getId(), null);
        } catch (RuntimeException e) {
            // 板块封存了、有了新的屏蔽词：再试也没用，告诉本人，内容可以拿回去改。别的错误先放回去，下一分钟再试
            boolean stuck = e instanceof BusinessException || System.currentTimeMillis() - capsule.getOpenTime().getTime() > GIVE_UP.toMillis();
            mapper.settle(id, stuck ? PostCapsule.STUCK : PostCapsule.BURIED, null, capsule.getOpenTime());
            if (stuck)
                notifier.send(capsule.getUserId(), capsule.getUserId(), "CAPSULE_STUCK", Map.of("title", capsule.getTitle()), null, null);
            if (!(e instanceof BusinessException))
                log.error("Capsule {} could not become a post", id, e);
        }
    }
}
