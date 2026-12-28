package com.yugao.service.business.brick;

import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.moderation.AdminNote;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.converter.UserConverter;
import com.yugao.domain.brick.BrickAccount;
import com.yugao.domain.brick.BrickLog;
import com.yugao.domain.brick.BrickTip;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.dto.brick.GrantBricksDTO;
import com.yugao.dto.brick.TipBricksDTO;
import com.yugao.enums.BrickReasonEnum;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.brick.BrickAccountMapper;
import com.yugao.mapper.brick.BrickLogMapper;
import com.yugao.mapper.brick.BrickTipMapper;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.vo.brick.BrickGrantVO;
import com.yugao.vo.brick.BrickLogPageVO;
import com.yugao.vo.brick.BrickLogVO;
import com.yugao.vo.brick.BrickTipTotalVO;
import com.yugao.vo.brick.CheckInVO;
import com.yugao.vo.brick.MyBricksVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 砖的获取、发放和花费。
 * 每次变动都先锁住这个人的账户，再写明细、改余额，所以同时来多少请求都不会算错，也不会变成负数。
 * 要同时动几个人的账户时，按用户 id 从小到大锁，免得互相等死。
 */
@Service
@RequiredArgsConstructor
public class BrickService {

    private static final int MAX_CHECK_IN = 10;

    private final BrickAccountMapper accountMapper;
    private final Anonymity anonymity;
    private final BrickLogMapper logMapper;
    private final BrickTipMapper tipMapper;
    private final BrickNotifier notifier;
    private final UserService userService;
    private final DiscussPostService discussPostService;
    private final CommentService commentService;

    @Value("${gforo.time-zone}")
    private ZoneId zone;

    private LocalDate today() {
        return LocalDate.now(zone);
    }

    /** 连续签到第几天给多少：5、6、7……最多 10 */
    static int checkInAmount(int streak) {
        return Math.min(BrickReasonEnum.CHECK_IN.getAmount() + streak - 1, MAX_CHECK_IN);
    }

    /** 锁住这个人的账户。第一次用到时开户，并送见面礼。 */
    private BrickAccount lock(Long userId) {
        BrickAccount account = accountMapper.lock(userId);
        if (account != null)
            return account;
        accountMapper.open(userId);
        account = accountMapper.lock(userId);
        BrickReasonEnum welcome = BrickReasonEnum.WELCOME;
        record(account, welcome.getAmount(), BrickLog.builder().reason(welcome).uniqueKey("welcome:" + userId));
        return account;
    }

    /** @return false 表示这件事已经记过，这次什么都没变 */
    private boolean record(BrickAccount account, int amount, BrickLog.BrickLogBuilder entry) {
        long after = account.getBalance() + amount;
        if (after < 0)
            throw new BusinessException(ResultCodeEnum.BRICKS_NOT_ENOUGH);
        int added = logMapper.add(entry.userId(account.getUserId()).amount(amount).balanceAfter(after)
                .day(today()).createTime(new Date()).build());
        if (added == 0)
            return false;
        accountMapper.setBalance(account.getUserId(), after);
        account.setBalance(after);
        return true;
    }

    /** 发帖、回复、被赞。超过当天的上限就不给了。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void earn(Long userId, BrickReasonEnum reason, String uniqueKey, Long postId, String note) {
        BrickAccount account = lock(userId);
        if (logMapper.countOnDay(userId, reason.name(), today()) >= reason.getDailyLimit())
            return;
        record(account, reason.getAmount(), BrickLog.builder().reason(reason).uniqueKey(uniqueKey).refId(postId).note(note));
    }

    /** 内容删掉了，收回当时给的。已经花掉的就算了。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void takeBack(String uniqueKey) {
        BrickLog earned = logMapper.findByKey(uniqueKey);
        if (earned == null)
            return;
        BrickAccount account = lock(earned.getUserId());
        int amount = (int) Math.min(earned.getAmount(), account.getBalance());
        if (amount > 0)
            record(account, -amount, BrickLog.builder().reason(BrickReasonEnum.UNDO)
                    .uniqueKey("undo:" + uniqueKey).refId(earned.getRefId()).note(earned.getNote()));
    }

    /** 删错了又恢复，把收回的还给他。收回的那条换一个键，以后再删时还能再收回一次。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void giveBack(String uniqueKey) {
        String key = "undo:" + uniqueKey;
        BrickLog undone = logMapper.findByKey(key);
        if (undone == null)
            return;
        BrickAccount account = lock(undone.getUserId());
        if (logMapper.renameKey(key, key + ":" + undone.getId()) == 0)
            return;
        record(account, -undone.getAmount(), BrickLog.builder().reason(BrickReasonEnum.RESTORED)
                .refId(undone.getRefId()).note(undone.getNote()));
    }

    /** 每天第一次来时调用，同一天再调用不会多给 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CheckInVO checkIn(Long userId) {
        BrickAccount account = lock(userId);
        LocalDate today = today();
        if (today.equals(account.getCheckInDate()))
            return new CheckInVO(0, account.getCheckInStreak(), account.getBalance());
        int streak = today.minusDays(1).equals(account.getCheckInDate()) ? account.getCheckInStreak() + 1 : 1;
        int amount = checkInAmount(streak);
        record(account, amount, BrickLog.builder().reason(BrickReasonEnum.CHECK_IN).uniqueKey("check-in:" + userId + ":" + today));
        account.setCheckInDate(today);
        account.setCheckInStreak(streak);
        accountMapper.updateById(account);
        return new CheckInVO(amount, streak, account.getBalance());
    }

    /** 还没开户的人也能看到见面礼，不用先做点什么 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MyBricksVO getMine(Long userId) {
        BrickAccount account = accountMapper.selectById(userId);
        if (account == null)
            account = lock(userId);
        LocalDate today = today();
        boolean checkedIn = today.equals(account.getCheckInDate());
        int streak = checkedIn || today.minusDays(1).equals(account.getCheckInDate()) ? account.getCheckInStreak() : 0;
        Map<String, Integer> done = new HashMap<>();
        logMapper.countByReasonOnDay(userId, today)
                .forEach(row -> done.put((String) row.get("reason"), ((Number) row.get("times")).intValue()));
        List<MyBricksVO.EarnRule> rules = Stream.of(BrickReasonEnum.POST, BrickReasonEnum.REPLY, BrickReasonEnum.LIKED)
                .map(rule -> new MyBricksVO.EarnRule(rule.name(), rule.getAmount(), rule.getDailyLimit(), done.getOrDefault(rule.name(), 0)))
                .toList();
        return new MyBricksVO(account.getBalance(), checkedIn, streak, checkInAmount(streak + 1), rules);
    }

    public BrickLogPageVO getLogs(Long userId, int page, int size) {
        Page<BrickLog> rows = logMapper.selectPage(new Page<>(page, size), new LambdaQueryWrapper<BrickLog>()
                .eq(BrickLog::getUserId, userId).orderByDesc(BrickLog::getId));
        Map<Long, SimpleUserVO> others = usersById(rows.getRecords().stream()
                .filter(BrickService::isTip).map(BrickLog::getOperatorId).toList());
        List<BrickLogVO> logs = rows.getRecords().stream().map(log -> {
            BrickLogVO vo = new BrickLogVO();
            BeanUtils.copyProperties(log, vo);
            if (isTip(log))
                vo.setOther(others.get(log.getOperatorId()));
            return vo;
        }).toList();
        return new BrickLogPageVO(rows.getTotal(), logs);
    }

    private static boolean isTip(BrickLog log) {
        return log.getReason() == BrickReasonEnum.TIP_IN || log.getReason() == BrickReasonEnum.TIP_OUT;
    }

    /** 送砖给帖子或回复的作者。返回送完后自己还有多少。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long tip(Long userId, TipBricksDTO dto) {
        DiscussPost post = discussPostService.getDiscussPostById(dto.getPostId());
        if (post == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        Comment comment = dto.getCommentId() == null ? null : commentService.findCommentById(dto.getCommentId());
        if (dto.getCommentId() != null && (comment == null || comment.getStatus() == StatusEnum.DELETED || !post.getId().equals(comment.getPostId())))
            throw new BusinessException(ResultCodeEnum.COMMENT_NOT_FOUND);
        Long authorId = comment == null ? post.getUserId() : comment.getUserId();
        // 送砖的记录会写明是谁和谁，匿名板块里不能送
        if (userId.equals(authorId) || anonymity.hides(post.getId()))
            throw new BusinessException(ResultCodeEnum.TIP_TO_SELF);
        User author = userService.getUserById(authorId);
        if (author == null || author.getStatus() == StatusEnum.DELETED)
            throw new BusinessException(ResultCodeEnum.USER_NOT_FOUND);

        BrickAccount first = lock(Math.min(userId, authorId));
        BrickAccount second = lock(Math.max(userId, authorId));
        BrickAccount mine = first.getUserId().equals(userId) ? first : second;
        BrickAccount theirs = mine == first ? second : first;
        String key = "tip:" + userId + ":" + dto.getRequestId();
        boolean sent = record(mine, -dto.getAmount(), BrickLog.builder().reason(BrickReasonEnum.TIP_OUT)
                .uniqueKey(key).refId(post.getId()).note(post.getTitle()).operatorId(authorId));
        if (!sent)
            return mine.getBalance();
        record(theirs, dto.getAmount(), BrickLog.builder().reason(BrickReasonEnum.TIP_IN)
                .refId(post.getId()).note(post.getTitle()).operatorId(userId));
        BrickTip tip = new BrickTip();
        tip.setFromUserId(userId);
        tip.setToUserId(authorId);
        tip.setPostId(post.getId());
        tip.setCommentId(comment == null ? 0L : comment.getId());
        tip.setAmount(dto.getAmount());
        tip.setCreateTime(new Date());
        tipMapper.insert(tip);
        notifier.send(userId, authorId, "TIP", Map.of("amount", dto.getAmount()),
                comment == null ? EntityTypeEnum.POST : EntityTypeEnum.COMMENT, comment == null ? post.getId() : comment.getId());
        return mine.getBalance();
    }

    public List<BrickTipTotalVO> getTips(Long postId) {
        return tipMapper.totalsInPost(postId);
    }

    /** 给一个人发砖，或者扣他的砖。扣的时候最多扣到 0。返回实际变动了多少。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int grant(Long operatorId, GrantBricksDTO dto) {
        User user = userService.getUserById(dto.getUserId());
        if (user == null || user.getStatus() == StatusEnum.DELETED)
            throw new BusinessException(ResultCodeEnum.USER_NOT_FOUND);
        AdminNote.about(user);
        BrickAccount account = lock(user.getId());
        int amount = (int) Math.max(dto.getAmount(), -account.getBalance());
        if (amount == 0)
            throw new BusinessException(dto.getAmount() == 0 ? ResultCodeEnum.PARAMETER_ERROR : ResultCodeEnum.BRICKS_NOT_ENOUGH);
        boolean done = record(account, amount, BrickLog.builder().reason(BrickReasonEnum.GRANT).note(dto.getNote().trim())
                .operatorId(operatorId).batch(dto.getRequestId()).uniqueKey("grant:" + dto.getRequestId() + ":" + user.getId()));
        AdminNote.add("amount", amount);
        AdminNote.add("note", dto.getNote());
        if (!done) // 同一次提交已经发过了
            AdminNote.skip();
        if (done && !operatorId.equals(user.getId()))
            notifier.send(operatorId, user.getId(), amount > 0 ? "GRANT" : "TAKEN",
                    Map.of("amount", Math.abs(amount), "note", dto.getNote().trim()), EntityTypeEnum.NULL, null);
        return amount;
    }

    /**
     * 给所有正常的用户发砖，返回发了多少人。
     * 用默认的可重复读：写明细时会锁住读到的账户，加余额之前别人改不了。
     */
    @Transactional
    public int grantEveryone(Long operatorId, GrantBricksDTO dto) {
        if (dto.getAmount() <= 0)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        lock(operatorId); // 同一个人的发放排队进行，下面才查得准
        long done = logMapper.selectCount(new LambdaQueryWrapper<BrickLog>()
                .eq(BrickLog::getReason, BrickReasonEnum.GRANT).eq(BrickLog::getBatch, dto.getRequestId()));
        if (done > 0) { // 同一次提交已经发过了
            AdminNote.skip();
            return Math.toIntExact(done);
        }

        Date now = new Date();
        accountMapper.openForEveryone();
        BrickReasonEnum welcome = BrickReasonEnum.WELCOME;
        logMapper.addForEveryone(welcome.getAmount(), welcome.name(), null, null, dto.getRequestId(), "welcome:", today(), now);
        accountMapper.applyBatch(welcome.name(), dto.getRequestId());

        String note = dto.getNote().trim();
        int people = logMapper.addForEveryone(dto.getAmount(), BrickReasonEnum.GRANT.name(), note, operatorId,
                dto.getRequestId(), "grant:" + dto.getRequestId() + ":", today(), now);
        accountMapper.applyBatch(BrickReasonEnum.GRANT.name(), dto.getRequestId());
        AdminNote.add("people", people);
        AdminNote.add("amount", dto.getAmount());
        AdminNote.add("note", note);
        notifier.send(operatorId, 0L, "GRANT", Map.of("amount", dto.getAmount(), "note", note), EntityTypeEnum.NULL, null);
        return people;
    }

    public List<BrickGrantVO> getRecentGrants(int limit) {
        List<BrickGrantVO> grants = logMapper.recentGrants(limit);
        Map<Long, SimpleUserVO> users = usersById(grants.stream()
                .flatMap(grant -> Stream.of(grant.getOperatorId(), grant.getUserId())).toList());
        grants.forEach(grant -> {
            grant.setOperator(users.get(grant.getOperatorId()));
            if (grant.getPeople() == 1)
                grant.setUser(users.get(grant.getUserId()));
        });
        return grants;
    }

    /** 给提议添砖。和改提议放在同一个事务里，见 BoardProposalService。返回 false 表示重复提交。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean spendOnProposal(Long userId, int amount, Long proposalId, String name, String requestId) {
        return record(lock(userId), -amount, BrickLog.builder().reason(BrickReasonEnum.BACK)
                .refId(proposalId).note(name).uniqueKey("back:" + userId + ":" + requestId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void refundProposal(Long userId, int amount, Long proposalId, String name) {
        record(lock(userId), amount, BrickLog.builder().reason(BrickReasonEnum.REFUND).refId(proposalId).note(name));
    }

    /** 够不够付这么多。在事务里问的话，到事务结束前都算数。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean has(Long userId, int amount) {
        return lock(userId).getBalance() >= amount;
    }

    /**
     * 帖子里的玩法押上、给出或退回砖，和改玩法自己的表放在同一个事务里。amount 是负数就是扣，不够扣会抛异常。
     * @return false 表示这个 uniqueKey 已经记过，这次什么都没变
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean move(Long userId, int amount, BrickReasonEnum reason, String uniqueKey, Long postId, String title) {
        return record(lock(userId), amount, BrickLog.builder().reason(reason).uniqueKey(uniqueKey).refId(postId).note(title));
    }

    public Map<Long, SimpleUserVO> usersById(Collection<Long> ids) {
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty())
            return Map.of();
        return userService.getUsersByIds(wanted).stream()
                .collect(Collectors.toMap(User::getId, Function.<User>identity().andThen(UserConverter::toSimpleVO)));
    }
}
