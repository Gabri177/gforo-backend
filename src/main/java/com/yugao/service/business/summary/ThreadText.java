package com.yugao.service.business.summary;

import com.yugao.domain.post.DiscussPost;
import com.yugao.mapper.summary.PostSummaryMapper.Answer;
import com.yugao.mapper.summary.PostSummaryMapper.Floor;
import com.yugao.util.content.Spoilers;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 把一个帖子写成给 AI 读的样子。谁写的一概不给，只说是不是楼主，所以匿名板块也能用。
 * 帖子太长时先放最热的几层，放满为止；读了多少会告诉看的人。
 */
record ThreadText(String text, /* 放进去了多少条回复 */ int seen, /* 层数对应哪条回复 */ Map<Integer, Long> floors) {

    /** 一共最多这么多字，多了又慢又贵 */
    static final int MAX = 40_000;
    static final int OPENING = 12_000;
    static final int ONE_FLOOR = 800, ONE_ANSWER = 300;

    private static final Pattern PICTURE = Pattern.compile("!\\[[^\\]\\n]{0,400}+]\\([^)\\n]{0,2000}+\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]\\n]{1,400}+)]\\([^)\\n]{0,2000}+\\)");

    static ThreadText of(DiscussPost post, List<Floor> hottest, List<Answer> answers) {
        Map<Long, List<Answer>> under = answers.stream().collect(Collectors.groupingBy(Answer::floor));
        String opening = clean(post.getContent(), OPENING);
        int left = MAX - opening.length();
        int seen = 0;
        SortedMap<Long, String> written = new TreeMap<>();
        Map<Integer, Long> floors = new HashMap<>();
        for (Floor floor : hottest) {
            StringBuilder part = new StringBuilder("<reply floor=\"" + floor.number() + "\"" + by(post, floor.userId()) + ">" + clean(floor.content(), ONE_FLOOR));
            List<Answer> inside = under.getOrDefault(floor.id(), List.of());
            for (Answer answer : inside)
                part.append("\n<answer").append(by(post, answer.userId())).append(">").append(clean(answer.content(), ONE_ANSWER)).append("</answer>");
            part.append("</reply>\n");
            if (part.length() > left)
                break;
            left -= part.length();
            seen += 1 + inside.size();
            written.put(floor.number(), part.toString());
            floors.put(floor.number().intValue(), floor.id());
        }
        String text = "<thread>\n<title>" + clean(post.getTitle(), 300) + "</title>\n<opening>" + opening + "</opening>\n"
                + String.join("", written.values()) + "</thread>";
        return new ThreadText(text, seen, floors);
    }

    private static String by(DiscussPost post, Long userId) {
        return userId != null && userId.equals(post.getUserId()) ? " by=\"author\"" : "";
    }

    /** 剧透不送出去，免得总结里说漏；尖括号换掉，正文里写的标签就不会和我们的混在一起。 */
    static String clean(String content, int max) {
        if (content == null)
            return "";
        String text = Spoilers.hide(content, "[spoiler]");
        text = PICTURE.matcher(text).replaceAll("[picture]");
        text = LINK.matcher(text).replaceAll("$1");
        text = text.replace('<', '‹').replace('>', '›').strip();
        return text.length() <= max ? text : text.substring(0, Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max) + "…";
    }
}
