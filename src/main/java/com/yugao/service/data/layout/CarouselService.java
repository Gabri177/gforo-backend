package com.yugao.service.data.layout;

import com.yugao.domain.layout.Carousel;
import java.util.List;
import java.util.Map;

public interface CarouselService {

    List<Carousel> getAllCarousels();

    /** 每条公告带了哪些帖子，按顺序。 */
    Map<Long, List<Long>> getPostIds();

    /** 没有这条公告时返回 false。 */
    boolean updateCarousel(Carousel carousel, List<Long> postIds);

    /** 新加的排在最前面。 */
    void addCarousel(Carousel carousel, List<Long> postIds);

    void deleteCarousel(Long id);

    /** 按给的顺序排，没给的接在后面，先后不变。 */
    void sortCarousels(List<Long> ids);
}
