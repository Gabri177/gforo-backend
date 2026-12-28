package com.yugao.service.business.community;

import com.yugao.service.limiter.LimitRules;
import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.CommunitySettingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/** 站长能改的社区设置：发言次数、过滤词、社区规则和隐私说明。 */
@Service
@RequiredArgsConstructor
public class CommunitySettings {

    public static final String POSTS = "community.limit.posts";
    public static final String REPLIES = "community.limit.replies";
    public static final String MESSAGES = "community.limit.messages";
    public static final String DAY_POSTS = "community.limit.day-posts";
    public static final String DAY_REPLIES = "community.limit.day-replies";
    public static final String DAY_MESSAGES = "community.limit.day-messages";
    public static final String WORDS = "community.words";
    public static final String RULES = "community.rules";
    public static final String PRIVACY = "community.privacy";
    public static final String TREASURES = "treasure.count";
    public static final String TREASURE_BRICKS = "treasure.bricks";

    private final SystemSettingMapper mapper;

    public record Page(String content, Date updateTime) {}

    private String text(String key) {
        SystemSetting row = mapper.selectById(key);
        return row == null || row.getSettingValue() == null ? "" : row.getSettingValue();
    }

    private int number(String key, int fallback) {
        try {
            return Integer.parseInt(text(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 每 10 分钟最多发几个帖子 */
    public int posts() {
        return number(POSTS, LimitRules.POST.max());
    }

    /** 每分钟最多回复几条 */
    public int replies() {
        return number(REPLIES, LimitRules.REPLY.max());
    }

    /** 每分钟最多发几条私信 */
    public int messages() {
        return number(MESSAGES, LimitRules.MESSAGE.max());
    }

    /** 一天最多发几个帖子 */
    public int dayPosts() {
        return number(DAY_POSTS, LimitRules.POST_DAY.max());
    }

    /** 一天最多回复几条 */
    public int dayReplies() {
        return number(DAY_REPLIES, LimitRules.REPLY_DAY.max());
    }

    /** 一天最多发几条私信 */
    public int dayMessages() {
        return number(DAY_MESSAGES, LimitRules.MESSAGE_DAY.max());
    }

    /** 每天藏几块金砖，0 是不玩 */
    public int treasures() {
        return number(TREASURES, 3);
    }

    /** 一块金砖值多少砖 */
    public int treasureBricks() {
        return number(TREASURE_BRICKS, 30);
    }

    public List<String> words() {
        return text(WORDS).lines().map(String::trim).filter(line -> !line.isEmpty()).distinct().toList();
    }

    /** 没改过时 content 是空的，由网站显示自带的那一份。 */
    public Page page(String name) {
        String key = switch (name) {
            case "rules" -> RULES;
            case "privacy" -> PRIVACY;
            default -> throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        };
        SystemSetting row = mapper.selectById(key);
        return row == null || row.getSettingValue() == null || row.getSettingValue().isBlank()
                ? new Page("", null) : new Page(row.getSettingValue(), row.getUpdateTime());
    }

    public CommunitySettingDTO all() {
        CommunitySettingDTO dto = new CommunitySettingDTO();
        dto.setPosts(posts());
        dto.setReplies(replies());
        dto.setMessages(messages());
        dto.setDayPosts(dayPosts());
        dto.setDayReplies(dayReplies());
        dto.setDayMessages(dayMessages());
        dto.setTreasures(treasures());
        dto.setTreasureBricks(treasureBricks());
        dto.setWords(String.join("\n", words()));
        dto.setRules(text(RULES));
        dto.setPrivacy(text(PRIVACY));
        return dto;
    }

    @Transactional
    public void update(CommunitySettingDTO dto, Long operatorId) {
        mapper.upsert(POSTS, dto.getPosts().toString(), operatorId);
        mapper.upsert(REPLIES, dto.getReplies().toString(), operatorId);
        mapper.upsert(MESSAGES, dto.getMessages().toString(), operatorId);
        mapper.upsert(DAY_POSTS, dto.getDayPosts().toString(), operatorId);
        mapper.upsert(DAY_REPLIES, dto.getDayReplies().toString(), operatorId);
        mapper.upsert(DAY_MESSAGES, dto.getDayMessages().toString(), operatorId);
        mapper.upsert(TREASURES, dto.getTreasures().toString(), operatorId);
        mapper.upsert(TREASURE_BRICKS, dto.getTreasureBricks().toString(), operatorId);
        mapper.upsert(WORDS, dto.getWords().lines().map(String::trim).filter(line -> !line.isEmpty())
                .distinct().collect(Collectors.joining("\n")), operatorId);
        mapper.upsert(RULES, dto.getRules().trim(), operatorId);
        mapper.upsert(PRIVACY, dto.getPrivacy().trim(), operatorId);
    }
}
