package com.yugao.controller.admin;

import com.yugao.aspect.Logged;
import com.yugao.enums.AdminActionEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.file.light.MediaService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** 压图片和视频的情况。开关和清晰度在 AdminUploadController。 */
@RestController
@RequestMapping("/admin/media")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('system:upload:any')")
public class AdminMediaController {

    private final MediaService media;

    @GetMapping
    public ResponseEntity<ResultFormat> get() {
        return ResultResponse.success(media.status());
    }

    /** 没压成的再试一次，不写 key 就是全部 */
    @Logged(AdminActionEnum.MEDIA_RETRY)
    @PostMapping("/retry")
    public ResponseEntity<ResultFormat> retry(@RequestParam(name = "key", required = false) String key) {
        media.retry(key);
        return ResultResponse.success(media.status());
    }

    /** 以前传的也压一遍 */
    @Logged(AdminActionEnum.MEDIA_OLDER_START)
    @PostMapping("/older")
    public ResponseEntity<ResultFormat> startOlder() {
        media.startOlder(SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(media.status());
    }

    @Logged(AdminActionEnum.MEDIA_OLDER_STOP)
    @DeleteMapping("/older")
    public ResponseEntity<ResultFormat> stopOlder() {
        media.stopOlder(SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(media.status());
    }
}
