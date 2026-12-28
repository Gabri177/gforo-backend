package com.yugao.mapper.open;

import com.yugao.mapper.friend.FriendMapper;
import com.yugao.mapper.system.CommunityMapper;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 匿名板块里，拉黑谁、关注谁，看到的都不能有变化。不然把可疑的人一个一个拉黑，看少了哪一条，就知道是谁写的。
 */
class AnonymousBoardQueriesTest {

    private static final Pattern BLOCKED = Pattern.compile("user_block");
    /** 拉黑只在不匿名的板块里算数 */
    private static final Pattern EXCEPT_ANONYMOUS = Pattern.compile("\\(b\\.anonymous = 1 OR NOT EXISTS\\(SELECT 1 FROM user_block k WHERE k\\.user_id = #\\{me} AND k\\.blocked_id = [pc]\\.user_id\\)\\)");

    private static String sql(Class<?> mapper, String method) {
        return Arrays.stream(mapper.getMethods()).filter(m -> m.getName().equals(method)).findFirst()
                .map(m -> String.join(" ", m.getAnnotation(Select.class).value())).orElseThrow();
    }

    private static long count(Pattern pattern, String text) {
        return pattern.matcher(text).results().count();
    }

    @Test
    void blockingSomebodyChangesNothingInAnonymousBoards() {
        List<String> checked = new ArrayList<>();
        for (var method : OpenMapper.class.getMethods()) {
            Select select = method.getAnnotation(Select.class);
            String sql = select == null ? "" : String.join(" ", select.value());
            // 私信不在哪个板块里，谁发的本来就写着
            if (count(BLOCKED, sql) == 0 || method.getName().equals("newMessages"))
                continue;
            assertEquals(count(BLOCKED, sql), count(EXCEPT_ANONYMOUS, sql), method.getName() + " leaves out blocked people in anonymous boards too");
            assertTrue(sql.contains("JOIN board b ON b.id = p.board_id"), method.getName() + ": b must be the board of the post");
            checked.add(method.getName());
        }
        assertEquals(List.of("newPosts", "newPostsIn", "newReplies", "newRepliesIn"), checked.stream().sorted().toList());
    }

    /** 好友的动态是按人找的，所以匿名板块里的一条都不能有，帖子和回复都是。 */
    @Test
    void friendsActivityLeavesOutAnonymousBoards() {
        String sql = sql(FriendMapper.class, "activity");
        assertEquals(2, count(Pattern.compile("FROM (discuss_post p|comment c) "), sql));
        assertEquals(2, count(Pattern.compile("JOIN board d ON d\\.id = p\\.board_id AND d\\.status = 1 AND d\\.anonymous = 0"), sql));
    }

    @Test
    void followingSomebodyDoesNotBringTheirAnonymousPosts() {
        for (String method : List.of("followedPostIds", "countFollowedPosts"))
            assertTrue(sql(CommunityMapper.class, method).contains("OR b.anonymous = 0 AND p.user_id IN"), method);
    }
}
