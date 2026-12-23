package com.yugao.controller.notification;

import com.yugao.result.ResultFormat;
import com.yugao.service.business.notification.NotificationBusinessService;
import com.yugao.service.handler.NoticeStream;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/notification")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationBusinessService notificationBusinessService;
    private final NoticeStream noticeStream;

    // 有新通知或新私信时推过来（SSE），只说有变化，不带内容。连接太多时返回 503，过一会儿再连
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamMyNotification() {
        SseEmitter emitter = noticeStream.join(SecurityUtils.mustGetLoginUserId());
        return emitter == null
                ? ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build()
                : ResponseEntity.ok().header("X-Accel-Buffering", "no").cacheControl(CacheControl.noStore()).body(emitter);
    }

    @GetMapping("/is-unread")
    public ResponseEntity<ResultFormat> isUnreadNotification(){
        return notificationBusinessService.isUnreadNotification();
    }

    @PreAuthorize("hasAnyAuthority('notification:all:own')")
    @GetMapping
    public ResponseEntity<ResultFormat> getAllMyNotification(
            @RequestParam(value = "currentPage", defaultValue = "1") Integer currentPage,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize,
            @RequestParam(value = "isAsc", defaultValue = "false") Boolean isAsc
    ){

        System.out.println("currentPage = " + currentPage +
                ", pageSize = " + pageSize + ", isAsc = " + isAsc);
        return notificationBusinessService.getAllMyNotification(currentPage, pageSize, isAsc);
    }

    @PreAuthorize("hasAnyAuthority('notification:unread:own')")
    @GetMapping("/unread")
    public ResponseEntity<ResultFormat> getMyUnreadNotification(
            @RequestParam(value = "currentPage", defaultValue = "1") Integer currentPage,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize
    ){

        System.out.println("currentPage = " + currentPage +
                ", pageSize = " + pageSize );
        return notificationBusinessService.getMyUnreadNotification(currentPage, pageSize);
    }

    @PreAuthorize("hasAnyAuthority('notification:read:own')")
    @GetMapping("/read")
    public ResponseEntity<ResultFormat> getMyReadNotification(
            @RequestParam(value = "currentPage", defaultValue = "1") Integer currentPage,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize
    ){

        System.out.println("currentPage = " + currentPage +
                ", pageSize = " + pageSize);
        return notificationBusinessService.getMyReadNotification(currentPage, pageSize);
    }


    @PreAuthorize("hasAnyAuthority('notification:mark-read-system:own')")
    @PutMapping("/{id}")
    public ResponseEntity<ResultFormat> readNotification(
            @PathVariable("id") Long id
    ){

        return notificationBusinessService.readNotification(id);
    }

    @PreAuthorize("hasAnyAuthority('notification:mark-read-all:own')")
    @PutMapping
    public ResponseEntity<ResultFormat> readAllNotification(){

        return notificationBusinessService.readAllNotification();
    }
}
