package com.yugao.service.business.proposal;

import com.yugao.service.business.moderation.AdminNote;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.service.business.community.ContentGuard;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.domain.board.Board;
import com.yugao.domain.proposal.BoardProposal;
import com.yugao.domain.proposal.ProposalBacking;
import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.proposal.BackProposalDTO;
import com.yugao.dto.proposal.ProposeBoardDTO;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.ProposalStatusEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.board.BoardMapper;
import com.yugao.mapper.proposal.BoardProposalMapper;
import com.yugao.mapper.proposal.ProposalBackingMapper;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.business.brick.BrickNotifier;
import com.yugao.service.business.brick.BrickService;
import com.yugao.vo.proposal.BoardProposalPageVO;
import com.yugao.vo.proposal.BoardProposalVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 提议建板块，大家用砖投票，凑够就自动建好；没凑够、被取消或驳回时，砖全部退回。
 * 每次变动都先锁住提议，再动各人的账户，顺序固定，不会互相等死。
 */
@Service
@RequiredArgsConstructor
public class BoardProposalService {

    /** 提议的人先垫的砖，免得有人随手乱提 */
    private static final int STAKE = 10;
    private static final int DAYS = 30;
    /** 每人最多添目标的五分之一，所以至少要五个人同意 */
    private static final int MIN_BACKERS = 5;
    private static final int DEFAULT_GOAL = 200;
    private static final String GOAL_KEY = "board-proposal.goal";
    /** 和前端约定的“没有图标” */
    private static final String NO_ICON = "-";

    private final ContentGuard contentGuard;
    private final MuteService muteService;
    private final BoardProposalMapper proposalMapper;
    private final ProposalBackingMapper backingMapper;
    private final BoardMapper boardMapper;
    private final SystemSettingMapper settingMapper;
    private final BrickService brickService;
    private final BrickNotifier notifier;

    private int goal() {
        SystemSetting saved = settingMapper.selectById(GOAL_KEY);
        return saved == null ? DEFAULT_GOAL : Integer.parseInt(saved.getSettingValue());
    }

    public void updateGoal(int goal, Long userId) {
        AdminNote.add("before", goal());
        AdminNote.add("after", goal);
        settingMapper.upsert(GOAL_KEY, String.valueOf(goal), userId);
    }

    private boolean boardExists(String name) {
        return boardMapper.selectCount(new LambdaQueryWrapper<Board>().eq(Board::getName, name)) > 0;
    }

    /** 正在凑的按进度排，快建成的在前；已经结束的按结束时间排 */
    public BoardProposalPageVO getPage(boolean open, int page, int size, Long userId) {
        QueryWrapper<BoardProposal> query = new QueryWrapper<>();
        if (open)
            query.eq("status", ProposalStatusEnum.OPEN).gt("deadline", new Date()).orderByDesc("raised / goal", "id");
        else // 自己取消的不用给大家看
            query.in("status", ProposalStatusEnum.BUILT, ProposalStatusEnum.REJECTED, ProposalStatusEnum.EXPIRED).orderByDesc("finish_time", "id");
        Page<BoardProposal> rows = proposalMapper.selectPage(new Page<>(page, size), query);
        boolean hasOpen = userId != null && proposalMapper.exists(new LambdaQueryWrapper<BoardProposal>()
                .eq(BoardProposal::getUserId, userId).eq(BoardProposal::getStatus, ProposalStatusEnum.OPEN));
        return new BoardProposalPageVO(rows.getTotal(), toVOs(rows.getRecords(), userId), goal(), STAKE, DAYS, hasOpen);
    }

    private List<BoardProposalVO> toVOs(List<BoardProposal> proposals, Long userId) {
        if (proposals.isEmpty())
            return List.of();
        Map<Long, SimpleUserVO> authors = brickService.usersById(proposals.stream().map(BoardProposal::getUserId).toList());
        Map<Long, Integer> mine = userId == null ? Map.of() : backingMapper
                .findMine(userId, proposals.stream().map(BoardProposal::getId).toList()).stream()
                .collect(Collectors.toMap(ProposalBacking::getProposalId, ProposalBacking::getAmount));
        return proposals.stream().map(proposal -> {
            BoardProposalVO vo = new BoardProposalVO();
            BeanUtils.copyProperties(proposal, vo);
            vo.setAuthor(authors.get(proposal.getUserId()));
            vo.setMine(mine.getOrDefault(proposal.getId(), 0));
            return vo;
        }).toList();
    }

    private BoardProposalVO toVO(BoardProposal proposal, Long userId) {
        return toVOs(List.of(proposal), userId).get(0);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BoardProposalVO propose(Long userId, ProposeBoardDTO dto) {
        String name = dto.getName().trim();
        muteService.check(userId);
        contentGuard.words(name, dto.getDescription());
        if (boardExists(name))
            throw new BusinessException(ResultCodeEnum.BOARD_NAME_TAKEN);
        LambdaQueryWrapper<BoardProposal> open = new LambdaQueryWrapper<BoardProposal>().eq(BoardProposal::getStatus, ProposalStatusEnum.OPEN);
        if (proposalMapper.selectCount(open.clone().eq(BoardProposal::getUserId, userId)) > 0)
            throw new BusinessException(ResultCodeEnum.PROPOSAL_ALREADY_OPEN);
        if (proposalMapper.selectCount(open.clone().eq(BoardProposal::getName, name)) > 0)
            throw new BusinessException(ResultCodeEnum.PROPOSAL_NAME_TAKEN);

        int goal = goal();
        Date now = new Date();
        BoardProposal proposal = new BoardProposal();
        proposal.setUserId(userId);
        proposal.setName(name);
        proposal.setDescription(dto.getDescription().trim());
        proposal.setGoal(goal);
        proposal.setPerPerson((goal + MIN_BACKERS - 1) / MIN_BACKERS);
        proposal.setRaised(STAKE);
        proposal.setBackers(1);
        proposal.setStatus(ProposalStatusEnum.OPEN);
        proposal.setCreateTime(now);
        proposal.setDeadline(Date.from(Instant.now().plus(DAYS, ChronoUnit.DAYS)));
        try {
            proposalMapper.insert(proposal);
        } catch (DuplicateKeyException e) { // 查完之后、写入之前，别人抢先提了，或者自己在别处提了
            throw new BusinessException(e.getMessage().contains("uniq_open_user") ? ResultCodeEnum.PROPOSAL_ALREADY_OPEN : ResultCodeEnum.PROPOSAL_NAME_TAKEN);
        }
        brickService.spendOnProposal(userId, STAKE, proposal.getId(), name, "stake:" + proposal.getId());
        backingMapper.add(proposal.getId(), userId, STAKE);
        return toVO(proposal, userId);
    }

    private BoardProposal lockOpen(Long id) {
        BoardProposal proposal = proposalMapper.lock(id);
        if (proposal == null)
            throw new BusinessException(ResultCodeEnum.PROPOSAL_NOT_FOUND);
        if (proposal.getStatus() != ProposalStatusEnum.OPEN)
            throw new BusinessException(ResultCodeEnum.PROPOSAL_CLOSED);
        return proposal;
    }

    /** 添砖。凑够时当场建好板块。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BoardProposalVO back(Long userId, Long id, BackProposalDTO dto) {
        BoardProposal proposal = lockOpen(id);
        if (!proposal.getDeadline().after(new Date()))
            throw new BusinessException(ResultCodeEnum.PROPOSAL_CLOSED);
        Integer mine = backingMapper.findAmount(id, userId);
        int room = Math.min(proposal.getPerPerson() - (mine == null ? 0 : mine), proposal.getGoal() - proposal.getRaised());
        if (room <= 0)
            throw new BusinessException(ResultCodeEnum.PROPOSAL_BACK_LIMIT);
        int amount = Math.min(dto.getAmount(), room);
        if (!brickService.spendOnProposal(userId, amount, id, proposal.getName(), dto.getRequestId()))
            return toVO(proposal, userId);
        backingMapper.add(id, userId, amount);
        proposal.setRaised(proposal.getRaised() + amount);
        if (mine == null)
            proposal.setBackers(proposal.getBackers() + 1);
        if (proposal.getRaised() < proposal.getGoal())
            proposalMapper.updateById(proposal);
        else if (boardExists(proposal.getName())) // 凑的这段时间里，管理员已经建了同名的板块
            close(proposal, ProposalStatusEnum.REJECTED, null, userId);
        else
            build(proposal, userId);
        return toVO(proposal, userId);
    }

    private void build(BoardProposal proposal, Long lastBacker) {
        Board board = new Board();
        board.setName(proposal.getName());
        board.setDescription(proposal.getDescription());
        board.setIconUrl(NO_ICON);
        board.setStatus(StatusEnum.NORMAL);
        board.setCreateTime(new Date());
        boardMapper.insert(board);
        proposal.setBoardId(board.getId());
        proposal.setStatus(ProposalStatusEnum.BUILT);
        proposal.setFinishTime(new Date());
        proposalMapper.updateById(proposal);
        for (ProposalBacking backing : backingMapper.findByProposal(proposal.getId())) {
            if (!backing.getUserId().equals(lastBacker)) // 最后添砖的人当场就看到了
                notifier.send(proposal.getUserId(), backing.getUserId(), "BUILT",
                        Map.of("name", proposal.getName(), "boardId", board.getId()), EntityTypeEnum.NULL, null);
        }
    }

    /** 撤回自己添的砖。提议的人要撤回，就得取消整个提议。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BoardProposalVO withdraw(Long userId, Long id) {
        BoardProposal proposal = lockOpen(id);
        if (proposal.getUserId().equals(userId))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        Integer mine = backingMapper.findAmount(id, userId);
        if (mine == null)
            return toVO(proposal, userId);
        backingMapper.remove(id, userId);
        proposal.setRaised(proposal.getRaised() - mine);
        proposal.setBackers(proposal.getBackers() - 1);
        proposalMapper.updateById(proposal);
        brickService.refundProposal(userId, mine, id, proposal.getName());
        return toVO(proposal, userId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancel(Long userId, Long id) {
        BoardProposal proposal = lockOpen(id);
        if (!proposal.getUserId().equals(userId))
            throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
        close(proposal, ProposalStatusEnum.CANCELLED, null, userId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reject(Long operatorId, Long id, String note) {
        BoardProposal proposal = lockOpen(id);
        AdminNote.about(proposal.getName());
        AdminNote.add("note", note);
        close(proposal, ProposalStatusEnum.REJECTED, note.trim(), operatorId);
    }

    public List<Long> findOverdue() {
        return proposalMapper.findOverdue(new Date());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void expire(Long id) {
        BoardProposal proposal = proposalMapper.lock(id);
        if (proposal.getStatus() == ProposalStatusEnum.OPEN && !proposal.getDeadline().after(new Date()))
            close(proposal, ProposalStatusEnum.EXPIRED, null, null);
    }

    /** 结束提议，把砖退给每个人。actor 自己刚操作过，不用再通知。 */
    private void close(BoardProposal proposal, ProposalStatusEnum status, String note, Long actor) {
        proposal.setStatus(status);
        proposal.setCloseNote(note);
        proposal.setFinishTime(new Date());
        proposalMapper.updateById(proposal);
        for (ProposalBacking backing : backingMapper.findByProposal(proposal.getId())) {
            brickService.refundProposal(backing.getUserId(), backing.getAmount(), proposal.getId(), proposal.getName());
            if (!backing.getUserId().equals(actor))
                notifier.send(actor == null ? proposal.getUserId() : actor, backing.getUserId(), "REFUND",
                        Map.of("name", proposal.getName(), "amount", backing.getAmount(), "status", status.name(), "note", note == null ? "" : note),
                        EntityTypeEnum.NULL, null);
        }
    }
}
