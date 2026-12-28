package com.yugao.service.business.community;

import com.yugao.mapper.system.CommunityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 正文里引用的帖子，写成 [标题](/post/编号)。写法和网站的 src/lib/quotes.ts 一致。 */
@Component
@RequiredArgsConstructor
public class Quotes {

    private static final Pattern QUOTE = Pattern.compile("(?<!!)\\[[^]\\n]{1,400}+]\\(/post/(\\d{1,15})(?![\\w/-])(?:[?#][\\w=&%#-]*)?\\)");

    private final CommunityMapper mapper;

    /** 引用了哪些帖子，按出现的顺序，不重复。 */
    static Set<Long> ids(String content) {
        Set<Long> res = new LinkedHashSet<>();
        if (content == null || !content.contains("](/post/"))
            return res;
        Matcher m = QUOTE.matcher(Mentions.withoutCode(content));
        while (m.find() && res.size() < Mentions.MAX)
            res.add(Long.valueOf(m.group(1)));
        return res;
    }

    /** 被引用的帖子是谁写的。看不到的帖子不算。 */
    public List<Long> authorsIn(String content) {
        Set<Long> ids = ids(content);
        return ids.isEmpty() ? List.of() : mapper.postAuthors(ids);
    }
}
