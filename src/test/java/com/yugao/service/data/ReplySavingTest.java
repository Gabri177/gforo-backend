package com.yugao.service.data;

import com.yugao.domain.comment.Comment;
import com.yugao.mapper.comment.CommentMapper;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.data.comment.impl.CommentServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReplySavingTest {

    @Mock
    private CommentMapper commentMapper;
    @Mock
    private CommunityMapper communityMapper;
    @InjectMocks
    private CommentServiceImpl service;

    private Comment reply() {
        Comment reply = new Comment();
        reply.setPostId(9L);
        return reply;
    }

    /** 存好以后，更新“最近回复”时碰上别人：只重来那一步，不能存两遍 */
    @Test
    void savesOnlyOnceWhenTheSecondStepHasToWait() {
        Comment reply = reply();
        when(commentMapper.insert(reply)).thenReturn(1);
        when(communityMapper.refreshLastReply(9L)).thenThrow(new CannotAcquireLockException("deadlock")).thenReturn(1);
        assertTrue(service.addComment(reply));
        verify(commentMapper, times(1)).insert(reply);
        verify(communityMapper, times(2)).refreshLastReply(9L);
    }

    @Test
    void triesAgainWhenSavingItselfHasToWait() {
        Comment reply = reply();
        when(commentMapper.insert(reply)).thenThrow(new CannotAcquireLockException("deadlock")).thenReturn(1);
        assertTrue(service.addComment(reply));
        verify(commentMapper, times(2)).insert(reply);
    }
}
