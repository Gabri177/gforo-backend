package com.yugao.service.business.community;

import com.yugao.domain.user.User;
import com.yugao.mapper.system.CommunityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 正文里的 @用户名。 */
@Component
@RequiredArgsConstructor
public class Mentions {

    /** 一条内容最多提醒几个人，再多就是骚扰了 */
    public static final int MAX = 10;
    private static final Pattern AT = Pattern.compile("(?<![\\p{Alnum}_@/.])@([\\p{L}\\p{N}_-]{1,20})");
    private static final Pattern CODE = Pattern.compile("```.*?(```|$)|`[^`\\n]*`", Pattern.DOTALL);

    private final CommunityMapper mapper;

    static String withoutCode(String content) {
        return CODE.matcher(content).replaceAll(" ");
    }

    private static List<String> tokens(String content) {
        if (content == null || content.indexOf('@') < 0)
            return List.of();
        List<String> res = new ArrayList<>();
        Matcher m = AT.matcher(withoutCode(content));
        while (m.find() && res.size() < 50)
            res.add(m.group(1).toLowerCase(Locale.ROOT));
        return res;
    }

    /** 名字后面常常直接接着中文，分不清到哪里为止，所以每种长度都查一下。 */
    public Map<String, User> lookup(Collection<String> contents) {
        Set<String> names = new HashSet<>();
        for (String content : contents)
            for (String token : tokens(content))
                for (int i = 1; i <= token.length(); i++)
                    names.add(token.substring(0, i));
        if (names.isEmpty())
            return Map.of();
        Map<String, User> res = new HashMap<>();
        for (User user : mapper.usersByNames(names))
            res.put(user.getUsername().toLowerCase(Locale.ROOT), user);
        return res;
    }

    /** 这条内容提到了谁，按出现的顺序，不重复。 */
    public static List<User> pick(String content, Map<String, User> known) {
        if (known.isEmpty())
            return List.of();
        Map<Long, User> res = new LinkedHashMap<>();
        for (String token : tokens(content))
            for (int i = token.length(); i > 0; i--) {
                User user = known.get(token.substring(0, i));
                if (user == null)
                    continue;
                res.putIfAbsent(user.getId(), user);
                break;
            }
        return res.values().stream().limit(MAX).toList();
    }

    public List<User> in(String content) {
        return pick(content, lookup(Collections.singletonList(content)));
    }
}
