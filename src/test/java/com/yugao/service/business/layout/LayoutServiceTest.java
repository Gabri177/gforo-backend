package com.yugao.service.business.layout;

import com.yugao.domain.board.Board;
import com.yugao.domain.layout.Carousel;
import com.yugao.domain.post.DiscussPost;
import com.yugao.dto.admin.AddCarouselDTO;
import com.yugao.dto.admin.UpdateCarouselDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.layout.impl.LayoutServiceImpl;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.layout.CarouselService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.handler.PostCards;
import com.yugao.vo.layout.CarouselVO;
import com.yugao.vo.post.CurrentPageItemVO;
import com.yugao.vo.post.SimpleDiscussPostVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LayoutServiceTest {

    private final CarouselService carousels = mock(CarouselService.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final BoardService boards = mock(BoardService.class);
    private final VOBuilder cards = mock(VOBuilder.class);
    private final LayoutService layout = new LayoutServiceImpl(carousels, new PostCards(posts, boards, cards));

    /** 帖子 1 到 3 在板块 1；帖子 9 在隐藏的板块 2；别的都删了。 */
    @BeforeEach
    void setUp() {
        Board shown = new Board();
        shown.setId(1L);
        when(boards.getAllBoard(StatusEnum.NORMAL)).thenReturn(List.of(shown));
        when(posts.getDiscussPostsByIds(anyList())).thenAnswer(call -> LongStream.of(1, 2, 3, 9)
                .filter(call.<List<Long>>getArgument(0)::contains).mapToObj(LayoutServiceTest::post).toList());
        when(cards.buildCurrentPageItemVOList(anyList())).thenAnswer(call -> call.<List<DiscussPost>>getArgument(0).stream().map(post -> {
            CurrentPageItemVO item = new CurrentPageItemVO();
            item.setDiscussPosts(new SimpleDiscussPostVO());
            item.getDiscussPosts().setId(post.getId());
            return item;
        }).toList());
    }

    private static DiscussPost post(long id) {
        DiscussPost post = new DiscussPost();
        post.setId(id);
        post.setBoardId(id == 9 ? 2L : 1L);
        return post;
    }

    private static Carousel carousel(long id) {
        Carousel carousel = new Carousel();
        carousel.setId(id);
        return carousel;
    }

    private static List<Long> ids(CarouselVO vo) {
        return vo.getPosts().stream().map(item -> item.getDiscussPosts().getId()).toList();
    }

    @Test
    void 帖子按站长选的顺序_看不到的不显示但是数得出来() {
        when(carousels.getAllCarousels()).thenReturn(List.of(carousel(20), carousel(10)));
        when(carousels.getPostIds()).thenReturn(Map.of(10L, List.of(3L, 404L, 1L, 9L)));
        List<CarouselVO> result = layout.getAllCarousels();
        assertEquals(List.of(20L, 10L), result.stream().map(CarouselVO::getId).toList());
        assertEquals(List.of(), ids(result.get(0)));
        assertEquals(0, result.get(0).getMissingPosts());
        assertEquals(List.of(3L, 1L), ids(result.get(1)));
        assertEquals(2, result.get(1).getMissingPosts());
    }

    @Test
    void 同一个帖子选了两次只算一次() {
        AddCarouselDTO dto = new AddCarouselDTO();
        dto.setPostIds(List.of(2L, 1L, 2L));
        layout.addCarousel(dto);
        verify(carousels).addCarousel(any(), eq(List.of(2L, 1L)));
    }

    @Test
    void 保存时帖子刚被删掉_整条都不保存() {
        for (long gone : new long[]{404, 9}) {
            AddCarouselDTO dto = new AddCarouselDTO();
            dto.setPostIds(List.of(1L, gone));
            assertEquals(ResultCodeEnum.POST_NOT_FOUND, assertThrows(BusinessException.class, () -> layout.addCarousel(dto)).getResultCode());
        }
        verify(carousels, never()).addCarousel(any(), any());
    }

    @Test
    void 改的公告已经被删了要说出来() {
        UpdateCarouselDTO dto = new UpdateCarouselDTO();
        dto.setId(5L);
        dto.setPostIds(null);
        assertEquals(ResultCodeEnum.ANNOUNCEMENT_NOT_FOUND, assertThrows(BusinessException.class, () -> layout.updateCarousel(dto)).getResultCode());
        verify(carousels).updateCarousel(any(), eq(List.of()));
    }
}
