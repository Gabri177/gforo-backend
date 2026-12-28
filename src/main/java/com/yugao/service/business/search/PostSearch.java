package com.yugao.service.business.search;

import com.yugao.domain.post.DiscussPost;
import com.yugao.mapper.post.PostSearchMapper;
import com.yugao.service.data.post.DiscussPostService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 搜帖子，用 MySQL 的全文索引（ngram，每两个字一段）。
 * 空格分开的每个词都要有，标题里有的排前面，再按相关程度，一样的新的在前。
 * 一篇也没有时，中文放宽成“有一部分就行”。
 */
@Component
@RequiredArgsConstructor
public class PostSearch {

    public record Found(List<DiscussPost> posts, long total) {}

    /** 索引里最短是两个字，更短的只能一篇篇看 */
    private static final int SHORTEST = 2;
    private static final int MAX_WORDS = 8;
    private static final int MAX_LENGTH = 100;

    private final PostSearchMapper mapper;
    private final DiscussPostService discussPostService;

    public Found search(String keyword, List<Long> boards, int page, int size) {
        List<String> words = words(keyword);
        if (words.isEmpty() || boards.isEmpty())
            return new Found(List.of(), 0);

        List<String> shorts = words.stream().filter(word -> length(word) < SHORTEST).map(PostSearch::like).toList();
        String match = words.stream().filter(word -> length(word) >= SHORTEST).map(word -> "+\"" + word + "\"").collect(Collectors.joining(" "));
        Found found = find(new PostSearchMapper.Query(match, true, shorts, like(String.join(" ", words)), boards), page, size);
        if (found.total() > 0)
            return found;
        // 英文每两个字母一段，放宽了什么都能搜到，所以只放宽中文
        String some = words.stream().filter(word -> length(word) >= SHORTEST && word.codePoints().anyMatch(PostSearch::eastAsian)).collect(Collectors.joining(" "));
        return some.isEmpty() ? found : find(new PostSearchMapper.Query(some, false, List.of(), like(some), boards), page, size);
    }

    private Found find(PostSearchMapper.Query query, int page, int size) {
        long total = mapper.count(query);
        long from = (long) (page - 1) * size;
        if (total <= from)
            return new Found(List.of(), total);
        // 先只排编号，正文等定下是哪几篇再取
        List<Long> ids = mapper.ids(query, from, size);
        Map<Long, DiscussPost> posts = discussPostService.getDiscussPostsByIds(ids).stream().collect(Collectors.toMap(DiscussPost::getId, Function.identity()));
        return new Found(ids.stream().map(posts::get).filter(Objects::nonNull).toList(), total);
    }

    /** 双引号在全文搜索里有特别的意思，别的符号放在双引号里就只是文字。 */
    static List<String> words(String keyword) {
        if (keyword == null) return List.of();
        String text = keyword.replace('"', ' ').replaceAll("[\\p{Cntrl}\\s\\u3000]+", " ").strip();
        if (text.codePointCount(0, text.length()) > MAX_LENGTH)
            text = text.substring(0, text.offsetByCodePoints(0, MAX_LENGTH));
        return Arrays.stream(text.split(" ")).filter(word -> !word.isBlank()).distinct().limit(MAX_WORDS).toList();
    }

    private static int length(String word) {
        return word.codePointCount(0, word.length());
    }

    static String like(String word) {
        return "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static boolean eastAsian(int c) {
        return Character.isIdeographic(c) || switch (Character.UnicodeScript.of(c)) {
            case HIRAGANA, KATAKANA, HANGUL -> true;
            default -> false;
        };
    }
}
