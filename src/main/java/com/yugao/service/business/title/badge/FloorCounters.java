package com.yugao.service.business.title.badge;

import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.mapper.egg.FloorEggMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 盖到整数层的次数。 */
@Configuration
class FloorCounters {

    private static BadgeCounter counter(TitleConditionTypeEnum type, FloorEggMapper mapper, int milestone, boolean every) {
        return new BasicCounters.Counter(type, user -> mapper.built(user, milestone, every), value -> mapper.builders(milestone, every, value));
    }

    @Bean
    BadgeCounter floor100Counter(FloorEggMapper mapper) {
        return counter(TitleConditionTypeEnum.FLOOR_100, mapper, 100, false);
    }

    @Bean
    BadgeCounter floor666Counter(FloorEggMapper mapper) {
        return counter(TitleConditionTypeEnum.FLOOR_666, mapper, 666, false);
    }

    @Bean
    BadgeCounter floor1000Counter(FloorEggMapper mapper) {
        return counter(TitleConditionTypeEnum.FLOOR_1000, mapper, 1000, true);
    }
}
