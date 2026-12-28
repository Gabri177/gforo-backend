package com.yugao.service.business.play.bounty;

import com.yugao.domain.brick.BrickAccount;
import com.yugao.domain.brick.BrickLog;
import com.yugao.domain.play.PostBounty;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.BountyStatusEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.brick.BrickAccountMapper;
import com.yugao.mapper.brick.BrickLogMapper;
import com.yugao.mapper.brick.BrickTipMapper;
import com.yugao.mapper.play.BountyMapper;
import com.yugao.mapper.play.BountyMapper.Answer;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.mapper.post.DiscussPostMapper;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.brick.BrickNotifier;
import com.yugao.service.business.brick.BrickService;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 不管怎么采纳、到期、删帖、恢复，所有人的砖加上押着的砖，总数都不变。 */
class BountiesTest {

    private static final long POST = 9, AUTHOR = 1, ANN = 2, BOB = 3, ADMIN = 7;
    private static final int TOTAL = 100 + 20 + 20;

    private final Map<Long, BrickAccount> accounts = new ConcurrentHashMap<>();
    private final Map<String, BrickLog> log = new ConcurrentHashMap<>();
    private final Map<Long, Integer> likes = new HashMap<>();
    private final List<Answer> answers = new ArrayList<>();
    private final DiscussPost post = new DiscussPost();
    /** 数据库里的那一行。锁住它的人做完一步才放开，和真的行锁一样 */
    private PostBounty row;
    private final ReentrantLock rowLock = new ReentrantLock();
    private Bounties bounties;

    @BeforeEach
    void setUp() {
        post.setId(POST);
        post.setUserId(AUTHOR);
        post.setTitle("怎么修水管");
        post.setStatus(StatusEnum.NORMAL);
        Map.of(AUTHOR, 100L, ANN, 20L, BOB, 20L).forEach((id, balance) -> {
            BrickAccount account = new BrickAccount();
            account.setUserId(id);
            account.setBalance(balance);
            accounts.put(id, account);
        });
        BrickAccountMapper accountMapper = mock(BrickAccountMapper.class);
        when(accountMapper.lock(anyLong())).thenAnswer(call -> accounts.get(call.<Long>getArgument(0)));
        BrickLogMapper logs = mock(BrickLogMapper.class);
        AtomicLong ids = new AtomicLong();
        when(logs.add(any())).thenAnswer(call -> {
            BrickLog entry = call.getArgument(0);
            return log.putIfAbsent(entry.getUniqueKey() == null ? "row" + ids.incrementAndGet() : entry.getUniqueKey(), entry) == null ? 1 : 0;
        });
        BrickService bricks = new BrickService(accountMapper, new Anonymity(mock(AnonymousMapper.class)), logs, mock(BrickTipMapper.class),
                mock(BrickNotifier.class), mock(UserService.class), mock(DiscussPostService.class), mock(CommentService.class));
        ReflectionTestUtils.setField(bricks, "zone", ZoneId.of("UTC"));

        BountyMapper mapper = mock(BountyMapper.class);
        when(mapper.lock(POST)).thenAnswer(call -> {
            rowLock.lock();
            return copy(row);
        });
        when(mapper.insert(any(PostBounty.class))).thenAnswer(call -> {
            row = copy(call.getArgument(0));
            return 1;
        });
        when(mapper.updateById(any(PostBounty.class))).thenAnswer(call -> {
            row = copy(call.getArgument(0));
            return 1;
        });
        when(mapper.answers(eq(POST), eq(AUTHOR), any())).thenAnswer(call -> {
            Long one = call.getArgument(2);
            return answers.stream().filter(answer -> one == null || one.equals(answer.id())).toList();
        });
        DiscussPostMapper posts = mock(DiscussPostMapper.class);
        when(posts.selectById(POST)).thenReturn(post);
        LikeService likeService = mock(LikeService.class);
        when(likeService.countLikeComments(any())).thenReturn(likes);
        bounties = new Bounties(mapper, posts, bricks, likeService);
    }

    @AfterEach
    void nothingIsLost() {
        assertEquals(TOTAL, total());
        assertTrue(accounts.values().stream().allMatch(account -> account.getBalance() >= 0));
        assertEquals(0, rowLock.getHoldCount());
    }

    private static PostBounty copy(PostBounty from) {
        if (from == null)
            return null;
        PostBounty to = new PostBounty();
        BeanUtils.copyProperties(from, to);
        return to;
    }

    private long total() {
        return accounts.values().stream().mapToLong(BrickAccount::getBalance).sum() + (row != null && row.getStatus() == BountyStatusEnum.OPEN ? row.getAmount() : 0);
    }

    private long balance(long user) {
        return accounts.get(user).getBalance();
    }

    /** 事务做完，不管成没成，都放开行锁 */
    private <T> T transaction(Callable<T> step) throws Exception {
        try {
            return step.call();
        } finally {
            while (rowLock.isHeldByCurrentThread())
                rowLock.unlock();
        }
    }

    private PostBounty settle() throws Exception {
        PostBounty done = transaction(() -> bounties.settle(POST));
        assertEquals(TOTAL, total());
        return done;
    }

    private void restore() throws Exception {
        post.setStatus(StatusEnum.NORMAL);
        post.setDeleteBy(null);
        transaction(() -> {
            bounties.reopen(post);
            return null;
        });
        assertEquals(TOTAL, total());
    }

    private void delete(Long by) {
        post.setStatus(StatusEnum.DELETED);
        post.setDeleteBy(by);
    }

    private void expire() {
        row.setDeadline(Date.from(Instant.now().minusSeconds(1)));
    }

    private static void fails(ResultCodeEnum code, org.junit.jupiter.api.function.Executable step) {
        assertEquals(code, assertThrows(BusinessException.class, step).getResultCode());
    }

    @Test
    void theAuthorPicksAnAnswer() throws Exception {
        bounties.open(post, 30, 7);
        assertEquals(70, balance(AUTHOR));
        answers.add(new Answer(50L, ANN));
        answers.add(new Answer(51L, BOB));
        PostBounty paid = transaction(() -> bounties.accept(POST, 51L));
        assertEquals(BountyStatusEnum.PAID, paid.getStatus());
        assertEquals(BOB, paid.getWinnerId());
        assertEquals(50, balance(BOB));
        fails(ResultCodeEnum.BOUNTY_CLOSED, () -> transaction(() -> bounties.accept(POST, 50L)));
        expire();
        assertNull(settle());
        // 给出去以后再删帖、恢复，砖都不再动
        delete(ADMIN);
        assertNull(settle());
        restore();
        assertEquals(BountyStatusEnum.PAID, row.getStatus());
        assertEquals(50, balance(BOB));
    }

    /** 自己写的、删掉的、停用了的账号，都查不出来 */
    @Test
    void someRepliesCannotWin() throws Exception {
        bounties.open(post, 30, 7);
        fails(ResultCodeEnum.BOUNTY_CANNOT_WIN, () -> transaction(() -> bounties.accept(POST, 77L)));
        assertEquals(BountyStatusEnum.OPEN, row.getStatus());
    }

    @Test
    void atTheDeadlineTheMostLikedWins() throws Exception {
        bounties.open(post, 30, 3);
        answers.addAll(List.of(new Answer(50L, ANN), new Answer(51L, BOB), new Answer(52L, ANN)));
        likes.putAll(Map.of(51L, 4, 52L, 4));
        assertNull(settle());
        expire();
        PostBounty done = settle();
        // 51 和 52 一样多，先回答的得
        assertEquals(51L, done.getCommentId());
        assertEquals(50, balance(BOB));
        assertNull(settle());
        assertEquals(50, balance(BOB));
    }

    @Test
    void withoutAnswersItComesBack() throws Exception {
        bounties.open(post, 30, 3);
        expire();
        assertEquals(BountyStatusEnum.RETURNED, settle().getStatus());
        assertEquals(100, balance(AUTHOR));
        delete(ADMIN);
        assertNull(settle());
        restore();
        assertEquals(BountyStatusEnum.RETURNED, row.getStatus());
        assertEquals(100, balance(AUTHOR));
    }

    /** 看完回答就删帖，砖拿不回去；没人回答就可以 */
    @Test
    void deletingItYourselfIsNotAWayOut() throws Exception {
        bounties.open(post, 30, 14);
        answers.add(new Answer(50L, ANN));
        delete(null);
        assertEquals(BountyStatusEnum.PAID, settle().getStatus());
        assertEquals(50, balance(ANN));
        assertEquals(70, balance(AUTHOR));
    }

    /** 管理员用管理员的办法删自己的帖子，也不能拿回去 */
    @Test
    void anAdminDeletingTheirOwnPostIsTheSame() throws Exception {
        bounties.open(post, 30, 14);
        answers.add(new Answer(50L, ANN));
        delete(AUTHOR);
        assertEquals(BountyStatusEnum.PAID, settle().getStatus());
        assertEquals(50, balance(ANN));
    }

    @Test
    void deletingItYourselfBeforeAnyAnswerReturnsIt() throws Exception {
        bounties.open(post, 30, 14);
        delete(null);
        assertEquals(BountyStatusEnum.RETURNED, settle().getStatus());
        assertEquals(100, balance(AUTHOR));
    }

    /** 管理员删、恢复、再删……每次都退、再押，加起来不变，删掉的时间也补回来 */
    @Test
    void adminDeletesAndRestoresAgainAndAgain() throws Exception {
        bounties.open(post, 30, 14);
        answers.add(new Answer(50L, ANN));
        for (int i = 0; i < 3; i++) {
            Date before = row.getDeadline();
            delete(ADMIN);
            assertEquals(BountyStatusEnum.WITHDRAWN, settle().getStatus());
            assertNull(settle());
            assertEquals(100, balance(AUTHOR));
            row.setFinishTime(Date.from(row.getFinishTime().toInstant().minus(Duration.ofDays(2))));
            restore();
            restore();
            assertEquals(BountyStatusEnum.OPEN, row.getStatus());
            assertEquals(70, balance(AUTHOR));
            long added = Duration.between(before.toInstant(), row.getDeadline().toInstant()).toMinutes();
            assertEquals(2 * 24 * 60, added, 1);
        }
        transaction(() -> bounties.accept(POST, 50L));
        assertEquals(50, balance(ANN));
    }

    /** 退回来的砖已经花掉了，恢复时就不再押 */
    @Test
    void restoringWithoutEnoughBricks() throws Exception {
        bounties.open(post, 90, 14);
        delete(ADMIN);
        settle();
        accounts.get(AUTHOR).setBalance(40L);
        accounts.get(BOB).setBalance(80L);
        restore();
        assertEquals(BountyStatusEnum.RETURNED, row.getStatus());
        assertEquals(40, balance(AUTHOR));
    }

    @Test
    void notMoreThanYouHave() {
        fails(ResultCodeEnum.BRICKS_NOT_ENOUGH, () -> bounties.open(post, 101, 7));
        row = null; // 事务会撤掉这一行
        assertEquals(100, balance(AUTHOR));
    }

    /** 点了好几条的采纳，同时又到期了：只有一个算数 */
    @Test
    void onlyOneWinsWhenEverythingHappensAtOnce() throws Exception {
        bounties.open(post, 30, 3);
        for (long id = 50; id < 58; id++)
            answers.add(new Answer(id, id % 2 == 0 ? ANN : BOB));
        expire();
        AtomicLong wins = new AtomicLong();
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Future<?>> all = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                long id = 50 + i % 8;
                boolean picked = i % 4 != 0;
                all.add(pool.submit(() -> {
                    try {
                        if (transaction(() -> picked ? bounties.accept(POST, id) : bounties.settle(POST)) != null)
                            wins.incrementAndGet();
                    } catch (BusinessException e) {
                        assertEquals(ResultCodeEnum.BOUNTY_CLOSED, e.getResultCode());
                    }
                    return null;
                }));
            }
            for (Future<?> one : all)
                one.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, wins.get());
        assertEquals(40 + 30, balance(ANN) + balance(BOB));
        assertEquals(70, balance(AUTHOR));
    }
}
