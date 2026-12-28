package com.yugao.service.business.play;

import com.yugao.service.business.play.challenge.Challenges;
import com.yugao.service.business.play.prophecy.Prophecies;
import com.yugao.service.business.play.relay.Relays;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 到时候了就往下走：预言揭晓、故事换下一轮、打卡结束。
 * 几台后端可以同时跑，每一步都是先在数据库里抢到才做，不会做两遍；这一次没做成，下一分钟再来。
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlayClock {

    private final Prophecies prophecies;
    private final Relays relays;
    private final Challenges challenges;

    @Scheduled(initialDelayString = "PT25S", fixedDelayString = "PT30S")
    void tick() {
        run("open the vote on prophecy", prophecies::due, prophecies::startChecking);
        run("settle prophecy", prophecies::overdue, prophecies::settle);
        run("end the round of story", relays::due, relays::endRound);
        run("finish challenge team", challenges::due, challenges::finish);
    }

    private static void run(String what, Supplier<List<Long>> due, Consumer<Long> step) {
        try {
            due.get().forEach(id -> {
                try {
                    step.accept(id);
                } catch (RuntimeException e) {
                    log.error("Failed to {} {}", what, id, e);
                }
            });
        } catch (RuntimeException e) {
            log.error("Failed to look for work: {}", what, e);
        }
    }
}
