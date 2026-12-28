package com.yugao.controller.admin;

import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.dto.system.GoogleSettingDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.google.GoogleSettings;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/settings/google")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('system:login:any')")
public class AdminGoogleController {

    private final GoogleSettings settings;

    @GetMapping
    public ResponseEntity<ResultFormat> get() {
        return ResultResponse.success(settings.view());
    }

    @Logged(AdminActionEnum.GOOGLE_SAVE)
    @PutMapping
    public ResponseEntity<ResultFormat> save(@Validated @RequestBody GoogleSettingDTO dto) {
        settings.save(dto, SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(settings.view());
    }
}
