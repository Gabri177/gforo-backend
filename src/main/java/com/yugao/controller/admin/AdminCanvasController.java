package com.yugao.controller.admin;

import com.yugao.aspect.Logged;
import com.yugao.enums.AdminActionEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.town.CanvasService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/town/canvas")
@RequiredArgsConstructor
public class AdminCanvasController {

    private final CanvasService canvas;

    /** 擦掉一块长方形，x、y 是左上角 */
    @Logged(AdminActionEnum.CANVAS_WIPE)
    @PreAuthorize("hasAuthority('town:canvas:wipe:any')")
    @DeleteMapping
    public ResponseEntity<ResultFormat> wipe(@RequestParam int x, @RequestParam int y, @RequestParam int width, @RequestParam int height) {
        canvas.wipe(x, y, width, height);
        return ResultResponse.success(null);
    }
}
