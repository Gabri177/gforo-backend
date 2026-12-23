package com.yugao.service.data.layout.impl;

import com.yugao.domain.layout.Carousel;
import com.yugao.domain.layout.CarouselPost;
import com.yugao.mapper.layout.CarouselMapper;
import com.yugao.service.data.layout.CarouselService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CarouselServiceImpl implements CarouselService {

    private final CarouselMapper carouselMapper;

    @Override
    public List<Carousel> getAllCarousels() {

        return carouselMapper.inOrder();
    }

    @Override
    public Map<Long, List<Long>> getPostIds() {

        return carouselMapper.links().stream().collect(Collectors.groupingBy(
                CarouselPost::getCarouselId, Collectors.mapping(CarouselPost::getPostId, Collectors.toList())));
    }

    @Override
    @Transactional
    public boolean updateCarousel(Carousel carousel, List<Long> postIds) {

        if (carouselMapper.selectById(carousel.getId()) == null)
            return false;
        carouselMapper.updateById(carousel);
        link(carousel.getId(), postIds);
        return true;
    }

    @Override
    @Transactional
    public void addCarousel(Carousel carousel, List<Long> postIds) {

        carousel.setSortOrder(carouselMapper.beforeFirst());
        carouselMapper.insert(carousel);
        link(carousel.getId(), postIds);
    }

    private void link(Long id, List<Long> postIds) {
        carouselMapper.unlink(id);
        for (int i = 0; i < postIds.size(); i++)
            carouselMapper.link(id, postIds.get(i), i);
    }

    @Override
    @Transactional
    public void deleteCarousel(Long id) {

        carouselMapper.unlink(id);
        carouselMapper.deleteById(id);
    }

    @Override
    @Transactional
    public void sortCarousels(List<Long> ids) {

        List<Long> known = carouselMapper.inOrder().stream().map(Carousel::getId).toList();
        LinkedHashSet<Long> order = new LinkedHashSet<>(ids);
        order.retainAll(known);
        order.addAll(known);
        List<Long> sorted = new ArrayList<>(order);
        for (int i = 0; i < sorted.size(); i++)
            carouselMapper.place(sorted.get(i), i);
    }
}
