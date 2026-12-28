package com.yugao.service.business.community;

import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.data.notification.NotificationService;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 有人发帖或回复时，告诉被 @ 的人、被引用的帖子的作者，和收藏了这个帖子的人。出错不影响发言。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReplyNotifier {

    private final Mentions mentions;
    private final Quotes quotes;
    private final CommunityMapper mapper;
    private final NotificationService notificationService;
    private final DiscussPostService discussPostService;
    private final Anonymity anonymity;

    /** 收藏的人可能很多，放到后面慢慢发 */
    private final ExecutorService later = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(5000), task -> {
        Thread thread = new Thread(task, "reply-notifier");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.CallerRunsPolicy());

    /** direct 是被直接回复的人，已经有通知了，不再重复提醒。 */
    public void replied(Comment comment, Long direct) {
        later.execute(() -> {
            try {
                Set<Long> done = new HashSet<>(List.of(comment.getUserId()));
                if (direct != null)
                    done.add(direct);
                tell(null, comment.getContent(), comment.getUserId(), EntityTypeEnum.COMMENT, comment.getId(), done);
                favorites(comment, done);
            } catch (Exception e) {
                log.warn("回复 {} 的提醒没发出去", comment.getId(), e);
            }
        });
    }

    public void posted(DiscussPost post) {
        later.execute(() -> {
            try {
                tell(null, post.getContent(), post.getUserId(), EntityTypeEnum.POST, post.getId(), new HashSet<>(List.of(post.getUserId())));
            } catch (Exception e) {
                log.warn("帖子 {} 的提醒没发出去", post.getId(), e);
            }
        });
    }

    /** 改过以后，只告诉新加上的人。原来就 @ 过、引用过的，不再提醒一次。 */
    public void edited(String before, String after, Long author, EntityTypeEnum type, Long entityId) {
        if (Objects.equals(before, after))
            return;
        later.execute(() -> {
            try {
                tell(before, after, author, type, entityId, new HashSet<>(List.of(author)));
            } catch (Exception e) {
                log.warn("{} {} 改过后的提醒没发出去", type, entityId, e);
            }
        });
    }

    /** 先告诉被 @ 的，再告诉被引用的，每人一条，一共最多 Mentions.MAX 个人。before 是改之前的内容，新发的是 null。 */
    private void tell(String before, String content, Long from, EntityTypeEnum type, Long entityId, Set<Long> done) {
        if (before != null) {
            mentions.in(before).forEach(user -> done.add(user.getId()));
            done.addAll(quotes.authorsIn(before));
        }
        Map<Long, NotificationTypeEnum> people = new LinkedHashMap<>();
        mentions.in(content).forEach(user -> people.putIfAbsent(user.getId(), NotificationTypeEnum.MENTION));
        quotes.authorsIn(content).forEach(id -> people.putIfAbsent(id, NotificationTypeEnum.QUOTE));
        people.keySet().removeAll(done);
        if (people.isEmpty())
            return;
        // 反复改同一条，也不能超过这么多人
        int left = Mentions.MAX - (before == null ? 0 : mapper.countTold(from, type.getValue(), entityId));
        // 匿名板块里不按拉黑来，少收到一条就等于说出了是谁
        boolean hidden = anonymity.hides(type, entityId);
        for (Map.Entry<Long, NotificationTypeEnum> person : people.entrySet()) {
            if (left <= 0)
                return;
            if (!hidden && mapper.hasBlocked(person.getKey(), from))
                continue;
            left--;
            done.add(person.getKey());
            notificationService.addNotification(build(from, person.getKey(), person.getValue(), type, entityId, null));
        }
    }

    private void favorites(Comment comment, Set<Long> done) {
        // 先查要新发的，再合并旧的，不然刚发的会被多加一次
        DiscussPost post = discussPostService.getDiscussPostById(comment.getPostId());
        // 只追楼主更新的人，楼主盖了新楼才告诉，楼主在楼里回别人的不算
        boolean byAuthor = post != null && comment.getUserId().equals(post.getUserId()) && comment.getEntityType() == CommentEntityTypeEnum.POST;
        List<Long> fresh = mapper.favoriteUsersToNotify(comment.getPostId(), comment.getUserId(), done, byAuthor);
        mapper.mergeFavoriteNotices(comment.getPostId(), comment.getId(), comment.getUserId(), done, new Date(), byAuthor);
        for (Long userId : fresh) {
            Notification not = build(comment.getUserId(), userId, NotificationTypeEnum.FAVORITE, EntityTypeEnum.COMMENT, comment.getId(), "1");
            notificationService.addNotification(not);
            if (not.getId() != null)
                mapper.setFavoriteNotice(userId, comment.getPostId(), not.getId());
        }
    }

    private static Notification build(Long from, Long to, NotificationTypeEnum type, EntityTypeEnum entityType, Long entityId, String content) {
        Notification not = new Notification();
        not.setSenderId(from);
        not.setTargetId(to);
        not.setType(type);
        not.setEntityType(entityType);
        not.setEntityId(entityId);
        not.setContent(content);
        not.setStatus(StatusEnum.NORMAL);
        return not;
    }

    @PreDestroy
    void stop() {
        later.shutdown();
    }
}
