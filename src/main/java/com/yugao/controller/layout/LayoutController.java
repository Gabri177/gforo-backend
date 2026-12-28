package com.yugao.controller.layout;

import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.dto.admin.AddCarouselDTO;
import com.yugao.dto.admin.CarouselOrderDTO;
import com.yugao.dto.admin.UpdateCarouselDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.layout.LayoutService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/layout")
@RequiredArgsConstructor
public class LayoutController {

    private final LayoutService layoutService;

    @GetMapping
    public ResponseEntity<ResultFormat> getCarousel(){

        return ResultResponse.success(layoutService.getAllCarousels());
    }

    @Logged(AdminActionEnum.ANNOUNCEMENT_UPDATE)
    @PreAuthorize("hasAnyAuthority('carousel:update:any')")
    @PutMapping("/carousel")
    public ResponseEntity<ResultFormat> updateCarousel(
            @Validated @RequestBody UpdateCarouselDTO updateCarouselDTO
            ){

        layoutService.updateCarousel(updateCarouselDTO);
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.ANNOUNCEMENT_ADD)
    @PreAuthorize("hasAnyAuthority('carousel:add:any')")
    @PostMapping("/carousel")
    public ResponseEntity<ResultFormat> addCarousel(
            @Validated @RequestBody AddCarouselDTO addCarouselDTO
    ){

        layoutService.addCarousel(addCarouselDTO);
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.ANNOUNCEMENT_DELETE)
    @PreAuthorize("hasAnyAuthority('carousel:delete:any')")
    @DeleteMapping("/carousel/{id}")
    public ResponseEntity<ResultFormat> deleteCarousel(
            @PathVariable(value = "id") Long id
    ){

        layoutService.deleteCarousel(id);
        return ResultResponse.success(null);
    }

    @Logged(AdminActionEnum.ANNOUNCEMENT_ORDER)
    @PreAuthorize("hasAnyAuthority('carousel:update:any')")
    @PutMapping("/carousel/order")
    public ResponseEntity<ResultFormat> sortCarousels(
            @Validated @RequestBody CarouselOrderDTO carouselOrderDTO
    ){

        layoutService.sortCarousels(carouselOrderDTO.getIds());
        return ResultResponse.success(null);
    }
}
