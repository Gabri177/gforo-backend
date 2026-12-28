package com.yugao.controller.admin;

import com.yugao.aspect.Logged;
import com.yugao.dto.system.CompressionDTO;
import com.yugao.dto.system.UploadLimitsDTO;
import com.yugao.enums.AdminActionEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.file.UploadSettings;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/settings/uploads")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('system:upload:any')")
public class AdminUploadController {

    private final UploadSettings settings;

    @GetMapping
    public ResponseEntity<ResultFormat> get() {
        return ResultResponse.success(settings.view());
    }

    /** 不保存，只看看这样改会让多少人变少 */
    @PostMapping("/check")
    public ResponseEntity<ResultFormat> check(@Validated @RequestBody UploadLimitsDTO dto) {
        return ResultResponse.success(settings.check(dto));
    }

    @Logged(AdminActionEnum.UPLOAD_SAVE)
    @PutMapping
    public ResponseEntity<ResultFormat> save(@Validated @RequestBody UploadLimitsDTO dto) {
        settings.save(dto, SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(settings.view());
    }

    @Logged(AdminActionEnum.COMPRESS_SAVE)
    @PutMapping("/compression")
    public ResponseEntity<ResultFormat> saveCompression(@Validated @RequestBody CompressionDTO dto) {
        settings.saveCompression(dto, SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(settings.compression());
    }
}
