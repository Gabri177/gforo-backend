package com.yugao.service.business.play;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.PlayKindEnum;

import java.util.List;
import java.util.Map;

/**
 * 帖子的一种玩法。写一个实现，加上 @Component 就接上了：发帖、看帖、列表、回复和删帖时都会来问它。
 * 自己的按钮（选边、采纳这些）另外写接口，路径用 /api/play/{玩法}/**。
 */
public interface PostPlay {

    PlayKindEnum kind();

    /** 能不能用在匿名板块里。要写明是谁、要给人发砖的，都不能。 */
    default boolean anonymous() {
        return true;
    }

    /** 发帖之前看看设置对不对，不对就抛 BusinessException。还不能写数据库。 */
    void check(JsonNode setting, Long userId);

    /** 帖子刚存好，把设置也存下来。抛异常的话，帖子会一起撤掉。 */
    void create(DiscussPost post, JsonNode setting);

    /** 帖子页上那一块要的数据。me 是正在看的人，没登录是 null。匿名板块里不能露出是谁。 */
    Object view(DiscussPost post, Long me);

    /** 列表卡片上的小标签要的数据，按帖子编号。要一次查完，不要一个个查。 */
    Map<Long, ?> cards(List<DiscussPost> posts);

    /** 回复之前，不让回就抛 BusinessException。 */
    default void checkReply(DiscussPost post, Long userId) {}

    /** 有人在这个帖子里发了新的一层，或者在楼里回复了。 */
    default void replied(DiscussPost post, Comment comment) {}

    /** 帖子删掉了。byAdmin 是管理员删的。 */
    default void deleted(DiscussPost post, boolean byAdmin) {}

    /** 管理员删错了又恢复。 */
    default void restored(DiscussPost post) {}
}
