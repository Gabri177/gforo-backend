package com.yugao.service.business.layout;

import com.yugao.dto.admin.AddCarouselDTO;
import com.yugao.dto.admin.UpdateCarouselDTO;
import com.yugao.vo.layout.CarouselVO;
import java.util.List;

public interface LayoutService {

    List<CarouselVO> getAllCarousels();
    void updateCarousel(UpdateCarouselDTO updateCarouselDTO);
    void addCarousel(AddCarouselDTO addCarouselDTO);
    void deleteCarousel(Long id);
    void sortCarousels(List<Long> ids);
}
