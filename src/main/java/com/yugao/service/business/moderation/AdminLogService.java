package com.yugao.service.business.moderation;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yugao.converter.UserConverter;
import com.yugao.domain.moderation.AdminLog;
import com.yugao.domain.user.User;
import com.yugao.enums.AdminActionEnum;
import com.yugao.mapper.moderation.AdminLogMapper;
import com.yugao.service.data.user.UserService;
import com.yugao.util.serialize.SerializeUtil;
import com.yugao.vo.moderation.AdminLogPageVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 管理员操作记录。只能加，不能改也不能删。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminLogService {

    private final AdminLogMapper mapper;
    private final UserService userService;

    /** 事情已经做完了，记不上也不能让它算失败，只在日志里留一句 */
    public void write(Long actorId, AdminActionEnum action, AdminNote note) {
        if (note.isSkipped())
            return;
        try {
            AdminLog row = new AdminLog();
            row.setActorId(actorId);
            row.setAction(action);
            row.setKind(action.getKind());
            row.setTargetType(note.getTargetType());
            row.setTargetId(note.getTargetId());
            row.setTargetName(note.getTargetName());
            row.setDetail(note.getDetail().isEmpty() ? null : SerializeUtil.toJson(note.getDetail()));
            row.setCreateTime(new Date());
            mapper.insert(row);
        } catch (RuntimeException e) {
            log.error("Admin action {} by user {} on {} {} was not recorded", action, actorId, note.getTargetType(), note.getTargetId(), e);
        }
    }

    public AdminLogPageVO page(int page, int size, AdminActionEnum.Kind kind, Long actorId) {
        Page<AdminLog> rows = mapper.selectPage(new Page<>(page, size), new LambdaQueryWrapper<AdminLog>()
                .eq(kind != null, AdminLog::getKind, kind)
                .eq(actorId != null, AdminLog::getActorId, actorId)
                .orderByDesc(AdminLog::getId));
        List<Long> actors = mapper.actors();
        Map<Long, SimpleUserVO> people = actors.isEmpty() ? Map.of() : userService.getUsersByIds(actors).stream()
                .collect(Collectors.toMap(User::getId, Function.<User>identity().andThen(UserConverter::toSimpleVO)));
        return new AdminLogPageVO(rows.getTotal(), rows.getRecords().stream().map(row -> new AdminLogPageVO.Row(row.getId(),
                people.getOrDefault(row.getActorId(), UserConverter.toSimpleVO(null)), row.getAction(), row.getTargetType(), row.getTargetId(),
                row.getTargetName(), row.getDetail(), row.getCreateTime())).toList(), actors.stream().map(people::get).filter(java.util.Objects::nonNull).toList());
    }
}
