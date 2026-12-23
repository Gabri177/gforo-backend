package com.yugao.service.business.layout.impl;

import com.yugao.converter.CarouselConverter;
import com.yugao.domain.board.Board;
import com.yugao.domain.layout.Carousel;
import com.yugao.domain.post.DiscussPost;
import com.yugao.dto.admin.AddCarouselDTO;
import com.yugao.dto.admin.UpdateCarouselDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.layout.LayoutService;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.layout.CarouselService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.vo.layout.CarouselVO;
import com.yugao.vo.post.CurrentPageItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LayoutServiceImpl implements LayoutService {

    private final CarouselService carouselService;
    private final DiscussPostService discussPostService;
    private final BoardService boardService;
    private final VOBuilder VOBuilder;

    @Override
    public List<CarouselVO> getAllCarousels() {

        Map<Long, List<Long>> linked = carouselService.getPostIds();
        List<DiscussPost> visible = visiblePosts(linked.values().stream().flatMap(List::stream).distinct().toList());
        Map<Long, CurrentPageItemVO> cards = VOBuilder.buildCurrentPageItemVOList(visible).stream()
                .collect(Collectors.toMap(item -> item.getDiscussPosts().getId(), Function.identity()));
        return carouselService.getAllCarousels().stream().map(carousel -> {
            List<Long> postIds = linked.getOrDefault(carousel.getId(), List.of());
            CarouselVO vo = CarouselConverter.toVO(carousel);
            vo.setPosts(postIds.stream().map(cards::get).filter(Objects::nonNull).toList());
            vo.setMissingPosts(postIds.size() - vo.getPosts().size());
            return vo;
        }).toList();
    }

    /** 删掉的、板块被隐藏的都不算。 */
    private List<DiscussPost> visiblePosts(Collection<Long> ids) {
        if (ids.isEmpty())
            return List.of();
        Set<Long> boards = boardService.getAllBoard(StatusEnum.NORMAL).stream().map(Board::getId).collect(Collectors.toSet());
        return discussPostService.getDiscussPostsByIds(List.copyOf(ids)).stream()
                .filter(post -> boards.contains(post.getBoardId())).toList();
    }

    /** 选好以后、保存之前，帖子可能刚被删掉。 */
    private List<Long> checked(List<Long> postIds) {
        List<Long> wanted = postIds == null ? List.of() : postIds.stream().distinct().toList();
        if (visiblePosts(wanted).size() < wanted.size())
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        return wanted;
    }

    @Override
    public void updateCarousel(UpdateCarouselDTO updateCarouselDTO) {

        Carousel carousel = CarouselConverter.toCarousel(updateCarouselDTO);
        carousel.setId(updateCarouselDTO.getId());
        if (!carouselService.updateCarousel(carousel, checked(updateCarouselDTO.getPostIds())))
            throw new BusinessException(ResultCodeEnum.ANNOUNCEMENT_NOT_FOUND);
    }

    @Override
    public void addCarousel(AddCarouselDTO addCarouselDTO) {

        carouselService.addCarousel(CarouselConverter.toCarousel(addCarouselDTO), checked(addCarouselDTO.getPostIds()));
    }

    @Override
    public void deleteCarousel(Long id) {

        carouselService.deleteCarousel(id);
    }

    @Override
    public void sortCarousels(List<Long> ids) {

        carouselService.sortCarousels(ids);
    }
}
