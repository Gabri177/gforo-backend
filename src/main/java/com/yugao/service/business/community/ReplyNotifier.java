package com.yugao.service.business.community;

import com.yugao.domain.comment.Comment;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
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
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 有人发帖或回复时，告诉被 @ 的人和收藏了这个帖子的人。出错不影响发言。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReplyNotifier {

    private final Mentions mentions;
    private final CommunityMapper mapper;
    private final NotificationService notificationService;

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
                mention(comment.getContent(), comment.getUserId(), EntityTypeEnum.COMMENT, comment.getId(), done);
                favorites(comment, done);
            } catch (Exception e) {
                log.warn("回复 {} 的提醒没发出去", comment.getId(), e);
            }
        });
    }

    public void posted(DiscussPost post) {
        later.execute(() -> {
            try {
                mention(post.getContent(), post.getUserId(), EntityTypeEnum.POST, post.getId(), new HashSet<>(List.of(post.getUserId())));
            } catch (Exception e) {
                log.warn("帖子 {} 的提醒没发出去", post.getId(), e);
            }
        });
    }

    private void mention(String content, Long from, EntityTypeEnum type, Long entityId, Set<Long> done) {
        for (User user : mentions.in(content)) {
            if (done.contains(user.getId()) || mapper.hasBlocked(user.getId(), from))
                continue;
            done.add(user.getId());
            notificationService.addNotification(build(from, user.getId(), NotificationTypeEnum.MENTION, type, entityId, null));
        }
    }

    private void favorites(Comment comment, Set<Long> done) {
        // 先查要新发的，再合并旧的，不然刚发的会被多加一次
        List<Long> fresh = mapper.favoriteUsersToNotify(comment.getPostId(), comment.getUserId(), done);
        mapper.mergeFavoriteNotices(comment.getPostId(), comment.getId(), comment.getUserId(), done, new Date());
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
