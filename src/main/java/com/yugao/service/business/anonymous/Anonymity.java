package com.yugao.service.business.anonymous;

import com.yugao.enums.EntityTypeEnum;
import com.yugao.converter.UserConverter;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 匿名板块。凡是要把“谁写的”交给页面的地方，都从这里过一遍：
 * 匿名板块里只给代号，编号、名字、头像和称号一样都不给，管理员也一样。
 * 真要处理违规，走 /admin/reveal，每看一次都会记下来。
 */
@Component
@RequiredArgsConstructor
public class Anonymity {

    /** 代号从 0 开始：除以 48 的余数是哪只小动物（和网站自带的 48 个头像一一对应），商是哪种心情。名字由前端按界面语言写 */
    private static final int ANIMALS = 48, MOODS = 14;
    static final int ALIASES = ANIMALS * MOODS;

    private final AnonymousMapper mapper;

    public Set<Long> boards() {
        return new HashSet<>(mapper.boards());
    }

    public boolean hides(Long postId) {
        return postId != null && mapper.hides(postId);
    }

    /** 这个帖子或者这条回复，在不在匿名板块里。 */
    public boolean hides(EntityTypeEnum type, Long id) {
        return type == EntityTypeEnum.COMMENT ? mapper.hidesReply(id) : type == EntityTypeEnum.POST && hides(id);
    }

    /** 别人能看到的发帖数和回复数。 */
    public long openPosts(Long userId) {
        return mapper.openPosts(userId);
    }

    public long openReplies(Long userId) {
        return mapper.openReplies(userId);
    }

    /** 在匿名板块里发了帖子、回了话，就领一个代号。以后在同一个帖子里一直用它。 */
    public void join(Long postId, Long userId) {
        if (!hides(postId))
            return;
        for (int tries = 0; tries < 50 && mapper.has(postId, userId) == 0; tries++)
            mapper.give(postId, userId, ThreadLocalRandom.current().nextInt(ALIASES));
    }

    /** posts 要包括页面上会出现的每一个帖子，没给的一律当成匿名。帖子可能已经删掉时用 ofIds。 */
    public Masks of(Collection<DiscussPost> posts) {
        Set<Long> boards = posts.isEmpty() ? Set.of() : boards();
        return masks(posts.stream().collect(Collectors.toMap(DiscussPost::getId, post -> boards.contains(post.getBoardId()), (one, other) -> one)));
    }

    /** 只知道编号时用。删掉的帖子也查得到，不会因为帖子没了就露出是谁。 */
    public Masks ofIds(Collection<Long> postIds) {
        List<Long> ids = postIds.stream().filter(Objects::nonNull).distinct().toList();
        return masks(ids.isEmpty() ? Map.of() : mapper.kinds(ids).stream()
                .collect(Collectors.toMap(AnonymousMapper.Kind::id, kind -> Boolean.TRUE.equals(kind.anonymous()))));
    }

    private Masks masks(Map<Long, Boolean> anonymous) {
        Set<Long> hidden = anonymous.keySet().stream().filter(anonymous::get).collect(Collectors.toSet());
        Map<Long, Map<Long, Integer>> aliases = hidden.isEmpty() ? Map.of() : mapper.aliases(hidden).stream()
                .collect(Collectors.groupingBy(AnonymousMapper.Alias::postId, Collectors.toMap(AnonymousMapper.Alias::userId, AnonymousMapper.Alias::alias)));
        return new Masks(anonymous, aliases, SecurityUtils.getLoginUserId());
    }

    public Masks of(DiscussPost post) {
        return of(List.of(post));
    }

    /** 这几个帖子里，每个人该怎么显示。 */
    public static final class Masks {

        /** 没在这个帖子里说过话的人，比如只点了赞，没有自己的代号 */
        private static final int NOBODY = -1;

        /** 每个帖子在不在匿名板块 */
        private final Map<Long, Boolean> anonymous;
        private final Map<Long, Map<Long, Integer>> aliases;
        private final Long me;

        private Masks(Map<Long, Boolean> anonymous, Map<Long, Map<Long, Integer>> aliases, Long me) {
            this.anonymous = anonymous;
            this.aliases = aliases;
            this.me = me;
        }

        /** 没查过的帖子也当成匿名：宁可少写一个名字，也不能说出不该说的。 */
        public boolean hides(Long postId) {
            return postId == null || anonymous.getOrDefault(postId, true);
        }

        /** user 是查到的那个人，可能已经注销。匿名时只给代号，和是不是自己写的。 */
        public SimpleUserVO show(Long postId, Long userId, User user) {
            return hides(postId) ? alias(postId, userId) : UserConverter.toSimpleVO(user);
        }

        /** 是哪个令牌代发的。匿名时只说是代发的（空字），令牌叫什么也可能让人认出来。 */
        public String via(Long postId, String token) {
            return token != null && hides(postId) ? "" : token;
        }

        public SimpleUserVO alias(Long postId, Long userId) {
            SimpleUserVO vo = new SimpleUserVO();
            int alias = postId == null || userId == null ? NOBODY : aliases.getOrDefault(postId, Map.of()).getOrDefault(userId, NOBODY);
            vo.setAlias(alias);
            // 后面带上 #anon，网站会给头像罩上一层夜色，和真的用这个头像的人区分开
            if (alias != NOBODY)
                vo.setHeaderUrl("/avatars/" + (alias % ANIMALS + 1) + ".svg#anon");
            vo.setMine(me != null && me.equals(userId));
            return vo;
        }
    }
}
