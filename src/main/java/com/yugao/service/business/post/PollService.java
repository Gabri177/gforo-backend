package com.yugao.service.business.post;

import com.yugao.dto.post.NewPollDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.post.PollMapper;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.vo.post.PollVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PollService {

    private final PollMapper mapper;
    private final DiscussPostService discussPostService;

    /** 选项不能有一样的。发帖前先查，免得帖子发出去了投票却没有。 */
    public static void check(NewPollDTO dto) {
        if (dto != null && dto.getOptions().stream().map(String::trim).distinct().count() != dto.getOptions().size())
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
    }

    @Transactional
    public void create(Long postId, NewPollDTO dto) {
        mapper.add(postId, dto.isMultiple(), dto.getDays() == 0 ? null : Date.from(Instant.now().plus(dto.getDays(), ChronoUnit.DAYS)));
        for (int i = 0; i < dto.getOptions().size(); i++)
            mapper.addOption(postId, dto.getOptions().get(i).trim(), i);
    }

    /** 没有投票时返回 null。 */
    public PollVO get(Long postId, Long me) {
        PollVO poll = mapper.find(postId);
        return poll == null ? null : fill(poll, postId, me);
    }

    private PollVO fill(PollVO poll, Long postId, Long me) {
        poll.setClosed(poll.getDeadline() != null && poll.getDeadline().before(new Date()));
        poll.setOptions(mapper.options(postId, me == null ? 0L : me));
        poll.setVoted(poll.getOptions().stream().anyMatch(PollVO.Option::isMine));
        poll.setVoters(mapper.voters(postId));
        if (!poll.isVoted() && !poll.isClosed())
            poll.getOptions().forEach(option -> option.setVotes(null));
        return poll;
    }

    /** 投过了还能改，直到结束。 */
    @Transactional
    public PollVO vote(Long postId, Long me, List<Long> optionIds) {
        if (discussPostService.getDiscussPostById(postId) == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        PollVO poll = mapper.lock(postId);
        if (poll == null)
            throw new BusinessException(ResultCodeEnum.POLL_NOT_FOUND);
        if (poll.getDeadline() != null && poll.getDeadline().before(new Date()))
            throw new BusinessException(ResultCodeEnum.POLL_CLOSED);
        Set<Long> known = mapper.options(postId, me).stream().map(PollVO.Option::getId).collect(Collectors.toSet());
        Set<Long> picked = new LinkedHashSet<>(optionIds);
        if (picked.isEmpty() || !known.containsAll(picked) || (!poll.isMultiple() && picked.size() > 1))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        mapper.clear(postId, me);
        picked.forEach(option -> mapper.vote(option, me, postId));
        return fill(poll, postId, me);
    }
}
