package com.yugao.service.handler;

import com.yugao.converter.CommentConverter;
import com.yugao.converter.PostConverter;
import com.yugao.converter.TitleConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.title.Title;
import com.yugao.domain.user.User;
import com.yugao.mapper.comment.CommentMapper.FloorNumber;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.business.play.Plays;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.title.TitleService;
import com.yugao.service.data.user.UserService;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.comment.CommentVO;
import com.yugao.vo.post.PostDetailVO;
import com.yugao.vo.title.SimpleTitleVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 帖子页要的数据。整页的人、称号、点赞都各查一次，楼再多查询次数也不变。 */
@Component
@RequiredArgsConstructor
public class PostHandler {

    private final CommentService commentService;
    private final UserService userService;
    private final LikeService likeService;
    private final TitleService titleService;
    private final Anonymity anonymity;
    private final Plays plays;

    public record Thread(PostDetailVO original, List<PostDetailVO> floors) {}

    /** onlyAuthor 是只看楼主：只留楼主盖的楼，层数还是原来的。 */
    public Thread load(DiscussPost post, Long page, Integer size, boolean isAsc, boolean onlyAuthor) {
        Map<Long, Long> numbers = new HashMap<>();
        List<Comment> floors = onlyAuthor ? authorFloors(post, page, size, isAsc, numbers) : commentService.findCommentsToPost(post.getId(), page, size, isAsc);
        List<Comment> underPost = commentService.findCommentsToPostFloor(post.getId());
        Map<Long, List<Comment>> underFloors = commentService.findCommentsInFloors(floors.stream().map(Comment::getId).toList())
                .stream().collect(Collectors.groupingBy(Comment::getEntityId));

        List<Comment> all = Stream.of(floors, underPost, underFloors.values().stream().flatMap(List::stream).toList()).flatMap(List::stream).toList();
        Page shared = new Page(post, all);

        PostDetailVO original = PostConverter.toPostDetailVO(post, shared.user(post.getUserId()), shared.replies(underPost),
                likeService.countLikePost(post.getId()), likeService.checkLikePost(post.getId()), shared.title(post.getUserId()));
        original.setVia(shared.masks.via(post.getId(), post.getVia()));
        original.setPlay(plays.view(post, SecurityUtils.getLoginUserId()));
        return new Thread(original, floors.stream().map(floor -> {
            PostDetailVO vo = PostConverter.toPostDetailVO(floor, shared.user(floor.getUserId()), shared.replies(underFloors.getOrDefault(floor.getId(), List.of())),
                    shared.likes.getOrDefault(floor.getId(), 0), shared.liked.contains(floor.getId()), shared.title(floor.getUserId()));
            vo.setNumber(numbers.get(floor.getId()));
            vo.setVia(shared.masks.via(post.getId(), floor.getVia()));
            return vo;
        }).toList());
    }

    private List<Comment> authorFloors(DiscussPost post, Long page, Integer size, boolean isAsc, Map<Long, Long> numbers) {
        List<FloorNumber> found = commentService.floorsOf(post.getId(), post.getUserId(), (page - 1) * size, size, isAsc);
        found.forEach(floor -> numbers.put(floor.id(), floor.number()));
        Map<Long, Comment> floors = commentService.findCommentsByIds(found.stream().map(FloorNumber::id).toList()).stream()
                .collect(Collectors.toMap(Comment::getId, Function.identity()));
        return found.stream().map(floor -> floors.get(floor.id())).filter(Objects::nonNull).toList();
    }

    /** 一页里大家共用的：谁写的、戴什么称号、多少赞。 */
    private final class Page {

        private final DiscussPost post;
        private final Anonymity.Masks masks;
        private final Map<Long, User> users;
        private final Map<Long, Title> titles;
        private final Map<Long, Integer> likes;
        private final Set<Long> liked;

        private Page(DiscussPost post, List<Comment> comments) {
            this.post = post;
            masks = anonymity.of(post);
            Set<Long> writers = comments.stream().map(Comment::getUserId).collect(Collectors.toSet());
            writers.add(post.getUserId());
            Set<Long> people = new HashSet<>(writers);
            comments.stream().map(Comment::getTargetId).filter(id -> id != null && id != 0).forEach(people::add);
            users = userService.getUsersByIds(new ArrayList<>(people)).stream().collect(Collectors.toMap(User::getId, Function.identity()));
            // 戴着什么称号也会让人猜出是谁
            titles = masks.hides(post.getId()) ? Map.of() : titleService.findTitlesByUserIds(writers);
            List<Long> ids = comments.stream().map(Comment::getId).toList();
            likes = likeService.countLikeComments(ids);
            liked = likeService.likedComments(ids);
        }

        private SimpleUserVO user(Long id) {
            return masks.show(post.getId(), id, users.get(id));
        }

        private SimpleTitleVO title(Long userId) {
            return titles.containsKey(userId) ? TitleConverter.toSimpleTitleVO(titles.get(userId)) : null;
        }

        private List<CommentVO> replies(List<Comment> comments) {
            return comments.stream().map(comment -> {
                CommentVO vo = CommentConverter.toCommentVO(comment,
                        comment.getTargetId() == null || comment.getTargetId() == 0 ? null : user(comment.getTargetId()),
                        user(comment.getUserId()), likes.getOrDefault(comment.getId(), 0), liked.contains(comment.getId()));
                vo.setVia(masks.via(post.getId(), comment.getVia()));
                return vo;
            }).toList();
        }
    }
}
