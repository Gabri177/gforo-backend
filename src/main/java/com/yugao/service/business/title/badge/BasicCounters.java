package com.yugao.service.business.title.badge;

import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.mapper.play.ChallengeMapper;
import com.yugao.mapper.play.ProphecyMapper;
import com.yugao.mapper.title.BadgeMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;

/** 连续签到、精华、发帖和回复。 */
@Configuration
class BasicCounters {

    record Counter(TitleConditionTypeEnum type, ToIntFunction<Long> counts, IntFunction<List<Long>> people) implements BadgeCounter {
        @Override
        public int count(Long userId) {
            return counts.applyAsInt(userId);
        }

        @Override
        public List<Long> reached(int value) {
            return people.apply(value);
        }
    }

    @Bean
    BadgeCounter checkInCounter(BadgeMapper mapper, @Value("${gforo.time-zone}") ZoneId zone) {
        return new Counter(TitleConditionTypeEnum.CHECK_IN, user -> mapper.streak(user, LocalDate.now(zone).minusDays(1)), mapper::streakOf);
    }

    @Bean
    BadgeCounter featuredCounter(BadgeMapper mapper) {
        return new Counter(TitleConditionTypeEnum.FEATURED, mapper::featured, mapper::featuredOf);
    }

    @Bean
    BadgeCounter postCounter(BadgeMapper mapper) {
        return new Counter(TitleConditionTypeEnum.POST_COUNT, mapper::posts, mapper::postsOf);
    }

    @Bean
    BadgeCounter prophecyCounter(ProphecyMapper mapper) {
        return new Counter(TitleConditionTypeEnum.PROPHECY, mapper::right, mapper::rightOf);
    }

    @Bean
    BadgeCounter challengeCounter(ChallengeMapper mapper) {
        return new Counter(TitleConditionTypeEnum.CHALLENGE, mapper::finished, mapper::finishedOf);
    }

    @Bean
    BadgeCounter commentCounter(BadgeMapper mapper) {
        return new Counter(TitleConditionTypeEnum.COMMENT_COUNT, mapper::comments, mapper::commentsOf);
    }
}
