package com.yugao.service.business.community;

import com.yugao.domain.user.User;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MentionsTest {

    private static Map<String, User> known(String... names) {
        return Arrays.stream(names).map(name -> {
            User user = new User();
            user.setId((long) name.hashCode());
            user.setUsername(name);
            return user;
        }).collect(Collectors.toMap(user -> user.getUsername().toLowerCase(Locale.ROOT), Function.identity()));
    }

    private static List<String> pick(String content, String... names) {
        return Mentions.pick(content, known(names)).stream().map(User::getUsername).toList();
    }

    @Test
    void takesTheLongestName() {
        assertEquals(List.of("xiaowang2"), pick("@xiaowang2你好", "xiaowang", "xiaowang2"));
        assertEquals(List.of("Xiaowang"), pick("@xiaoWANG，在吗 @xiaowang", "Xiaowang"));
    }

    @Test
    void skipsMailsLinksAndCode() {
        assertEquals(List.of(), pick("a@xiaowang.com https://x.com/@xiaowang `@xiaowang`\n```\n@xiaowang\n```", "xiaowang"));
    }
}
