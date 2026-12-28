package com.yugao.service.business.search;

import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.converter.UserConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.business.community.TopicService;
import com.yugao.service.business.community.Topics;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.vo.comment.CommentHitsVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CommentSearchService {

    private final CommunityMapper mapper;
    private final UserService userService;
    private final DiscussPostService discussPostService;
    private final TopicService topicService;
    private final Anonymity anonymity;

    public CommentHitsVO search(String keyword, int page, int size) {
        CommentHitsVO vo = new CommentHitsVO();
        vo.setTotalRows(0L);
        vo.setHits(List.of());
        String word = keyword == null ? "" : keyword.trim();
        if (word.isEmpty() || word.length() > 100)
            return vo;
        String topic = Topics.only(word);
        // 百分号和下划线在这里是普通的字
        String escaped = word.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        vo.setTotalRows(topic != null ? topicService.count(topic).getReplies() : mapper.countComments(escaped));
        List<Comment> comments = topic != null ? topicService.replies(topic, page, size) : mapper.searchComments(escaped, (page - 1) * size, size);
        vo.setHits(hits(comments));
        return vo;
    }

    /** 补上是谁写的、在哪个帖子里。 */
    public List<CommentHitsVO.Hit> hits(List<Comment> comments) {
        if (comments.isEmpty())
            return List.of();
        Map<Long, User> users = userService.getUsersByIds(comments.stream().map(Comment::getUserId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, DiscussPost> posts = discussPostService.getDiscussPostsByIds(comments.stream().map(Comment::getPostId).distinct().toList())
                .stream().collect(Collectors.toMap(DiscussPost::getId, Function.identity()));
        Anonymity.Masks masks = anonymity.of(posts.values());
        return comments.stream().filter(comment -> posts.containsKey(comment.getPostId())).map(comment -> {
            CommentHitsVO.Hit hit = new CommentHitsVO.Hit();
            hit.setId(comment.getId());
            hit.setContent(comment.getContent());
            hit.setCreateTime(comment.getCreateTime());
            hit.setAuthor(masks.show(comment.getPostId(), comment.getUserId(), users.get(comment.getUserId())));
            hit.setPostId(comment.getPostId());
            hit.setPostTitle(posts.get(comment.getPostId()).getTitle());
            hit.setBoardId(posts.get(comment.getPostId()).getBoardId());
            return hit;
        }).toList();
    }
}
