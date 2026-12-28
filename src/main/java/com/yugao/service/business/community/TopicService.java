package com.yugao.service.business.community;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.mapper.system.TopicMapper;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.vo.post.TopicVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 记下帖子和回复里用到的话题，按话题找。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TopicService {

    /** 最近这么多天里用得多的，算热门 */
    private static final Duration RECENT = Duration.ofDays(30);

    private final TopicMapper mapper;

    public void saved(DiscussPost post) {
        save(EntityTypeEnum.POST, post.getId(), post.getUserId(), of(post.getTitle(), post.getContent()));
    }

    public void saved(Comment comment) {
        save(EntityTypeEnum.COMMENT, comment.getId(), comment.getUserId(), Topics.in(comment.getContent()));
    }

    /** 标题和正文里的都算。 */
    public static Map<String, String> of(String title, String content) {
        Map<String, String> res = Topics.in(title);
        Topics.in(content).forEach(res::putIfAbsent);
        return res;
    }

    /** 新发的和改过的都走这里：多出来的加上，去掉了的删掉。出错不影响发言。 */
    private void save(EntityTypeEnum type, Long id, Long user, Map<String, String> wanted) {
        try {
            DeadlockRetry.run(() -> {
                Set<String> old = new HashSet<>(mapper.keysOf(type.getValue(), id));
                wanted.forEach((key, name) -> {
                    if (!old.remove(key))
                        mapper.use(idOf(key, name), type.getValue(), id, user, new Date());
                });
                if (!old.isEmpty())
                    mapper.drop(type.getValue(), id, old);
            });
        } catch (Exception e) {
            log.warn("{} {} 的话题没记下来", type, id, e);
        }
    }

    private Long idOf(String key, String name) {
        Long id = mapper.idOf(key);
        if (id != null)
            return id;
        mapper.add(name, key);
        return mapper.idOf(key);
    }

    /** 没写字时给热门的，写了就给名字里有这几个字的。 */
    public List<TopicVO> find(String query, int size) {
        String word = query == null ? "" : query.strip();
        if (word.startsWith("#") || word.startsWith("＃"))
            word = word.substring(1);
        if (word.isEmpty())
            return mapper.hot(Date.from(Instant.now().minus(RECENT)), size);
        String key = Topics.key(word);
        if (key.length() > 40)
            return List.of();
        return mapper.find(key, key.replace("!", "!!").replace("%", "!%").replace("_", "!_"), size);
    }

    /** 还没人用过时，数量都是 0。 */
    public TopicVO get(String name) {
        String key = Topics.only("#" + name);
        TopicVO topic = key == null ? null : mapper.get(key);
        if (topic != null)
            return topic;
        TopicVO none = new TopicVO();
        none.setName(name);
        return none;
    }

    public List<DiscussPost> posts(String key, int page, int size) {
        return mapper.posts(key, (long) (page - 1) * size, size);
    }

    public List<Comment> replies(String key, int page, int size) {
        return mapper.replies(key, (long) (page - 1) * size, size);
    }

    /** key 是 Topics.only 给的统一写法。 */
    public TopicVO count(String key) {
        TopicVO topic = mapper.get(key);
        return topic == null ? new TopicVO() : topic;
    }

    // —— 关注话题
    /** 话题的统一写法。不像话题的名字，当成没有这个话题。 */
    public static String keyOf(String name) {
        String key = name == null ? null : Topics.only("#" + name.strip());
        if (key == null)
            throw new BusinessException(ResultCodeEnum.TOPIC_NOT_FOUND);
        return key;
    }

    /** 还没人用过的也能关注，等着有人来写第一篇。 */
    public void follow(Long me, String name, boolean follow) {
        String key = keyOf(name);
        if (follow)
            mapper.follow(me, idOf(key, name.strip()));
        else
            mapper.unfollow(me, key);
    }

    public boolean follows(Long me, String name) {
        String key = me == null ? null : Topics.only("#" + name);
        return key != null && mapper.follows(me, key);
    }

    public List<TopicVO> followed(Long me) {
        return mapper.followed(me);
    }
}
