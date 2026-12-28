package com.yugao.service.business.moderation;

import com.yugao.domain.moderation.UserMute;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.moderation.UserMuteMapper;
import com.yugao.vo.moderation.MuteVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.Map;
import java.util.stream.Collectors;

/** 限时禁言：不能发帖、回复、改内容、改名字和简介、发私信、提议板块。还能看、点赞、收藏、投票。 */
@Service
@RequiredArgsConstructor
public class MuteService {

    private final UserMuteMapper mapper;

    /** 没有在禁言，或者已经到时间了，是 null */
    public MuteVO current(Long userId) {
        UserMute mute = mapper.selectById(userId);
        return isOver(mute) ? null : MuteVO.of(mute);
    }

    public Map<Long, MuteVO> current(Collection<Long> userIds) {
        if (userIds.isEmpty())
            return Map.of();
        return mapper.selectBatchIds(userIds).stream().filter(mute -> !isOver(mute))
                .collect(Collectors.toMap(UserMute::getUserId, MuteVO::of));
    }

    private static boolean isOver(UserMute mute) {
        return mute == null || !mute.getUntilTime().after(new Date());
    }

    /** 要说话之前先问一声。在禁言就报错，并告诉对方到什么时候、为什么。 */
    public void check(Long userId) {
        MuteVO mute = current(userId);
        if (mute != null)
            throw new BusinessException(ResultCodeEnum.USER_MUTED, mute);
    }

    public MuteVO mute(Long operatorId, Long userId, int hours, String reason) {
        Date now = new Date();
        UserMute mute = new UserMute();
        mute.setUserId(userId);
        // 数据库只存到秒，这里也去掉零头，前后说的时间才一样
        mute.setUntilTime(Date.from(Instant.ofEpochSecond(now.toInstant().plus(Duration.ofHours(hours)).getEpochSecond())));
        mute.setReason(reason == null ? "" : reason.trim());
        mute.setOperatorId(operatorId);
        mute.setCreateTime(now);
        mapper.save(mute);
        return MuteVO.of(mute);
    }

    /** @return 本来就没有在禁言时是 false */
    public boolean lift(Long userId) {
        boolean muted = current(userId) != null;
        mapper.deleteById(userId);
        return muted;
    }
}
