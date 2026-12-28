package com.yugao.service.business.layout.impl;

import com.yugao.service.business.moderation.AdminNote;
import com.yugao.converter.CarouselConverter;
import com.yugao.domain.layout.Carousel;
import com.yugao.dto.admin.AddCarouselDTO;
import com.yugao.dto.admin.UpdateCarouselDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.layout.LayoutService;
import com.yugao.service.data.layout.CarouselService;
import com.yugao.service.handler.PostCards;
import com.yugao.vo.layout.CarouselVO;
import com.yugao.vo.post.CurrentPageItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class LayoutServiceImpl implements LayoutService {

    private final CarouselService carouselService;
    private final PostCards postCards;

    @Override
    public List<CarouselVO> getAllCarousels() {

        Map<Long, List<Long>> linked = carouselService.getPostIds();
        Map<Long, CurrentPageItemVO> cards = postCards.of(linked.values().stream().flatMap(List::stream).toList());
        return carouselService.getAllCarousels().stream().map(carousel -> {
            List<Long> postIds = linked.getOrDefault(carousel.getId(), List.of());
            CarouselVO vo = CarouselConverter.toVO(carousel);
            vo.setPosts(postIds.stream().map(cards::get).filter(Objects::nonNull).toList());
            vo.setMissingPosts(postIds.size() - vo.getPosts().size());
            return vo;
        }).toList();
    }

    /** 选好以后、保存之前，帖子可能刚被删掉。 */
    private List<Long> checked(List<Long> postIds) {
        List<Long> wanted = postIds == null ? List.of() : postIds.stream().distinct().toList();
        if (!postCards.allVisible(wanted))
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        return wanted;
    }

    @Override
    public void updateCarousel(UpdateCarouselDTO updateCarouselDTO) {

        Carousel carousel = CarouselConverter.toCarousel(updateCarouselDTO);
        carousel.setId(updateCarouselDTO.getId());
        AdminNote.about(carousel.getTitle());
        if (!carouselService.updateCarousel(carousel, checked(updateCarouselDTO.getPostIds())))
            throw new BusinessException(ResultCodeEnum.ANNOUNCEMENT_NOT_FOUND);
    }

    @Override
    public void addCarousel(AddCarouselDTO addCarouselDTO) {
        AdminNote.about(addCarouselDTO.getTitle());

        carouselService.addCarousel(CarouselConverter.toCarousel(addCarouselDTO), checked(addCarouselDTO.getPostIds()));
    }

    @Override
    public void deleteCarousel(Long id) {
        carouselService.getAllCarousels().stream().filter(carousel -> carousel.getId().equals(id))
                .findFirst().ifPresentOrElse(carousel -> AdminNote.about(carousel.getTitle()), AdminNote::skip);
        carouselService.deleteCarousel(id);
    }

    @Override
    public void sortCarousels(List<Long> ids) {

        carouselService.sortCarousels(ids);
    }
}
