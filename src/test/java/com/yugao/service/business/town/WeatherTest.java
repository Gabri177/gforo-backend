package com.yugao.service.business.town;

import com.yugao.enums.ReactionKindEnum;
import com.yugao.mapper.town.TownMapper.Busiest;
import com.yugao.service.business.town.Weather.*;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 不依赖数据库，可以单独运行 */
class WeatherTest {

    private static final Map<ReactionKindEnum, Long> NONE = Map.of();
    private static final Busiest QUIET = null;

    private static void expect(Sky sky, Why why, long count, Air air) {
        Weather weather = Weather.of(air);
        assertEquals(sky + " " + why + " " + count, weather.sky() + " " + weather.why() + " " + weather.count());
    }

    @Test
    void recordDay() {
        expect(Sky.METEOR, Why.RECORD, 40, new Air(9, 3, 0, NONE, 40, 39, 12, QUIET));
        // 追平不算，刚开张几天的也不算，几句话的“纪录”更不算
        expect(Sky.SUNNY, Why.LIVELY, 9, new Air(9, 3, 0, NONE, 39, 39, 12, QUIET));
        expect(Sky.SUNNY, Why.LIVELY, 9, new Air(9, 3, 0, NONE, 40, 39, 4, QUIET));
        expect(Sky.SUNNY, Why.LIVELY, 9, new Air(9, 3, 0, NONE, 19, 5, 12, QUIET));
    }

    @Test
    void argumentsBringRain() {
        Busiest heated = new Busiest(7L, "豆腐脑甜还是咸", 18, 3);
        Weather weather = Weather.of(new Air(30, 25, 0, NONE, 30, 200, 20, heated));
        assertEquals(new Weather(Sky.RAIN, Why.DEBATE, 18, new Weather.Post(7L, "豆腐脑甜还是咸")), weather);
        // 一样多的话，说的人也多，就只是热闹
        expect(Sky.BREEZE, Why.STEADY, 30, new Air(30, 25, 0, NONE, 30, 200, 20, new Busiest(7L, "", 18, 7)));
        // 大家在笑，不是在吵
        expect(Sky.SUNNY, Why.LAUGH, 6, new Air(30, 25, 0, Map.of(ReactionKindEnum.LAUGH, 6L), 30, 200, 20, heated));
        // 一个人自言自语写连载，也不是在吵
        expect(Sky.BREEZE, Why.STEADY, 30, new Air(30, 25, 0, NONE, 30, 200, 20, new Busiest(7L, "", 18, 1)));
    }

    @Test
    void puzzledFaces() {
        expect(Sky.RAIN, Why.PUZZLED, 5, new Air(8, 8, 0, Map.of(ReactionKindEnum.PUZZLED, 5L, ReactionKindEnum.CHEER, 4L), 8, 90, 20, QUIET));
        expect(Sky.BREEZE, Why.STEADY, 8, new Air(8, 8, 0, Map.of(ReactionKindEnum.PUZZLED, 5L, ReactionKindEnum.LEARNED, 5L), 8, 90, 20, QUIET));
    }

    @Test
    void fogWhenQuiet() {
        expect(Sky.FOG, Why.SILENT, 3, new Air(0, 0, 0, NONE, 0, 0, 0, QUIET));
        expect(Sky.FOG, Why.SLOW, 2, new Air(2, 20, 0, NONE, 60, 90, 20, QUIET));
        // 小论坛三小时一两句很平常，不是起雾
        expect(Sky.BREEZE, Why.STEADY, 1, new Air(1, 3.9, 0, NONE, 1, 9, 20, QUIET));
    }

    @Test
    void sunny() {
        expect(Sky.SUNNY, Why.LIVELY, 45, new Air(45, 30, 0, NONE, 45, 300, 20, QUIET));
        expect(Sky.BREEZE, Why.STEADY, 44, new Air(44, 30, 0, NONE, 45, 300, 20, QUIET));
        expect(Sky.SUNNY, Why.WARM, 12, new Air(5, 5, 12, NONE, 5, 300, 20, QUIET));
    }

    /** 三两句话的帖子不值得专门指给人看 */
    @Test
    void onlyBusyPostsAreNamed() {
        assertNull(Weather.of(new Air(8, 8, 0, NONE, 8, 90, 20, new Busiest(7L, "x", 2, 2))).post());
        assertNotNull(Weather.of(new Air(8, 8, 0, NONE, 8, 90, 20, new Busiest(7L, "x", 3, 2))).post());
    }
}
