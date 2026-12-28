package com.yugao.service.business.play;

import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.dto.post.NewPlayDTO;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.vo.post.PlayVO;
import com.fasterxml.jackson.databind.node.MissingNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 找到帖子用的是哪种玩法，把事情交给它。玩法出错时只少了那一块，帖子照样能看、能回、能删。 */
@Slf4j
@Component
public class Plays {

    private final ObjectProvider<PostPlay> found;
    private volatile Map<PlayKindEnum, PostPlay> plays;

    public Plays(ObjectProvider<PostPlay> found) {
        this.found = found;
    }

    /** 用到时才找：玩法自己也要用到发帖、通知这些，一开始就找会互相等 */
    private PostPlay of(PlayKindEnum kind) {
        if (plays == null)
            plays = found.stream().collect(Collectors.toMap(PostPlay::kind, Function.identity()));
        return kind == null ? null : plays.get(kind);
    }

    private PostPlay must(NewPlayDTO play) {
        PostPlay found = of(play.getKind());
        if (found == null)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        return found;
    }

    public void check(NewPlayDTO play, Long userId, boolean anonymous) {
        if (play == null)
            return;
        PostPlay found = must(play);
        if (anonymous && !found.anonymous())
            throw new BusinessException(ResultCodeEnum.PLAY_NOT_ANONYMOUS);
        found.check(play.getSetting() == null ? MissingNode.getInstance() : play.getSetting(), userId);
    }

    public void create(DiscussPost post, NewPlayDTO play) {
        if (play != null)
            must(play).create(post, play.getSetting() == null ? MissingNode.getInstance() : play.getSetting());
    }

    public PlayVO view(DiscussPost post, Long me) {
        PostPlay play = of(post.getPlay());
        if (play == null)
            return null;
        try {
            Object data = play.view(post, me);
            return data == null ? null : new PlayVO(post.getPlay(), data);
        } catch (RuntimeException e) {
            log.error("Failed to show the {} of post {}", post.getPlay(), post.getId(), e);
            return null;
        }
    }

    public Map<Long, PlayVO> cards(List<DiscussPost> posts) {
        Map<Long, PlayVO> cards = new HashMap<>();
        posts.stream().filter(post -> of(post.getPlay()) != null).collect(Collectors.groupingBy(DiscussPost::getPlay)).forEach((kind, group) -> {
            try {
                of(kind).cards(group).forEach((id, data) -> cards.put(id, new PlayVO(kind, data)));
            } catch (RuntimeException e) {
                log.error("Failed to show {} on the cards", kind, e);
            }
        });
        return cards;
    }

    public void checkReply(DiscussPost post, Long userId) {
        PostPlay play = of(post.getPlay());
        if (play != null)
            play.checkReply(post, userId);
    }

    public void replied(DiscussPost post, Comment comment) {
        tell(post, play -> play.replied(post, comment));
    }

    public void deleted(DiscussPost post, boolean byAdmin) {
        tell(post, play -> play.deleted(post, byAdmin));
    }

    public void restored(DiscussPost post) {
        tell(post, play -> play.restored(post));
    }

    private void tell(DiscussPost post, Consumer<PostPlay> what) {
        PostPlay play = post == null ? null : of(post.getPlay());
        if (play == null)
            return;
        try {
            what.accept(play);
        } catch (RuntimeException e) {
            log.error("The {} of post {} did not keep up", post.getPlay(), post.getId(), e);
        }
    }
}
