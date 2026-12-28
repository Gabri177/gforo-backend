package com.yugao.controller.town;

import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.town.CanvasService;
import com.yugao.service.business.town.TownService;
import com.yugao.service.handler.PixelStream;
import com.yugao.service.limiter.VisitorAddress;
import com.yugao.util.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 小镇：城市和天气、像素画布、那年今日。看不用登录，画要登录。 */
@RestController
@RequestMapping("/town")
@RequiredArgsConstructor
public class TownController {

    private final TownService town;
    private final CanvasService canvas;
    private final PixelStream stream;
    private final VisitorAddress visitorAddress;

    @GetMapping
    public ResponseEntity<ResultFormat> town() {
        return ResultResponse.success(town.town());
    }

    @GetMapping("/memories")
    public ResponseEntity<ResultFormat> memories() {
        return ResultResponse.success(town.memories());
    }

    @GetMapping("/canvas")
    public ResponseEntity<ResultFormat> canvas() {
        return ResultResponse.success(canvas.now());
    }

    @GetMapping("/canvas/of/{season}")
    public ResponseEntity<ResultFormat> canvasOf(@PathVariable String season) {
        return ResultResponse.success(canvas.of(season));
    }

    // 有人落笔或擦掉时推过来（SSE）。连接太多时返回 503，过一会儿再连
    @GetMapping(value = "/canvas/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamPixels(HttpServletRequest request) {
        SseEmitter emitter = stream.join(SecurityUtils.getLoginUserId(), visitorAddress.of(request), visitorAddress.ours(request));
        return emitter == null
                ? ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build()
                : ResponseEntity.ok().header("X-Accel-Buffering", "no").cacheControl(CacheControl.noStore()).body(emitter);
    }

    /** 这个点是谁画的，没人画过是 null */
    @GetMapping("/canvas/pixel/{x}/{y}")
    public ResponseEntity<ResultFormat> pixel(@PathVariable int x, @PathVariable int y) {
        return ResultResponse.success(canvas.at(x, y));
    }

    /** 我还要等几秒才能画 */
    @GetMapping("/canvas/wait")
    public ResponseEntity<ResultFormat> waiting() {
        return ResultResponse.success(canvas.wait(SecurityUtils.mustGetLoginUserId()));
    }

    /** 返回下一笔要等几秒。能点赞的人就能画。 */
    @PreAuthorize("hasAuthority('like:post')")
    @PutMapping("/canvas/pixel/{x}/{y}/{colour}")
    public ResponseEntity<ResultFormat> paint(@PathVariable int x, @PathVariable int y, @PathVariable int colour) {
        return ResultResponse.success(canvas.paint(SecurityUtils.mustGetLoginUserId(), x, y, colour));
    }
}
