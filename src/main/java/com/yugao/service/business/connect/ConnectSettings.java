package com.yugao.service.business.connect;

import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.connect.ConnectSettingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.business.moderation.AdminNote;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Date;

/** 多久要本人重新点一次，站长在后台能改。 */
@Component
@RequiredArgsConstructor
public class ConnectSettings {

    static final String IDLE = "connect.idle-days", AGE = "connect.age-days";
    static final int DEFAULT_IDLE = 30, DEFAULT_AGE = 180;

    private final SystemSettingMapper mapper;
    private final TransactionTemplate transaction;

    /** idle：这么久没用过。age：连上这么久，一直在用也算。 */
    public record Periods(Duration idle, Duration age) {

        /** 提前多久提醒。时间本来就短的，不能刚连上就提醒。 */
        Duration notice() {
            Duration quarter = (idle.compareTo(age) < 0 ? idle : age).dividedBy(4);
            return quarter.compareTo(Duration.ofDays(7)) < 0 ? quarter : Duration.ofDays(7);
        }
    }

    public record View(int idleDays, int ageDays, int idleDefault, int ageDefault, Date updateTime) {}

    private int days(String key, int otherwise) {
        SystemSetting row = mapper.selectById(key);
        try {
            return row == null || row.getSettingValue() == null ? otherwise : Math.max(1, Integer.parseInt(row.getSettingValue()));
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    public Periods periods() {
        return new Periods(Duration.ofDays(days(IDLE, DEFAULT_IDLE)), Duration.ofDays(days(AGE, DEFAULT_AGE)));
    }

    public View view() {
        SystemSetting last = mapper.selectById(IDLE);
        return new View(days(IDLE, DEFAULT_IDLE), days(AGE, DEFAULT_AGE), DEFAULT_IDLE, DEFAULT_AGE, last == null ? null : last.getUpdateTime());
    }

    public void save(ConnectSettingDTO dto, Long userId) {
        if (dto.idleDays() > dto.ageDays())
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        AdminNote.add("idleDays", dto.idleDays());
        AdminNote.add("ageDays", dto.ageDays());
        transaction.executeWithoutResult(status -> {
            mapper.upsert(IDLE, dto.idleDays().toString(), userId);
            mapper.upsert(AGE, dto.ageDays().toString(), userId);
        });
    }
}
