package com.yugao.converter;

import com.yugao.domain.layout.Carousel;
import com.yugao.dto.admin.AddCarouselDTO;
import com.yugao.vo.layout.CarouselVO;

public class CarouselConverter {

    public static Carousel toCarousel(AddCarouselDTO dto) {
        Carousel carousel = new Carousel();
        carousel.setImageUrl(dto.getImageUrl());
        carousel.setTitle(dto.getTitle());
        carousel.setDescription(dto.getDescription());
        // 没填也要写成空的，不然原来的链接去不掉
        carousel.setTargetUrl(dto.getTargetUrl() == null ? "" : dto.getTargetUrl());
        carousel.setOpenPost(dto.isOpenPost());
        return carousel;
    }

    public static CarouselVO toVO(Carousel carousel) {
        CarouselVO vo = new CarouselVO();
        vo.setId(carousel.getId());
        vo.setImageUrl(carousel.getImageUrl());
        vo.setTitle(carousel.getTitle());
        vo.setDescription(carousel.getDescription());
        vo.setTargetUrl(carousel.getTargetUrl());
        vo.setOpenPost(Boolean.TRUE.equals(carousel.getOpenPost()));
        vo.setCreatedAt(carousel.getCreatedAt());
        vo.setUpdatedAt(carousel.getUpdatedAt());
        return vo;
    }
}
