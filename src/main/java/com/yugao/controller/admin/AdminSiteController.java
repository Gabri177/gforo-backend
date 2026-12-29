package com.yugao.controller.admin;

import com.yugao.aspect.Logged;
import com.yugao.dto.system.SiteSettingDTO;
import com.yugao.enums.AdminActionEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.system.SiteSettings;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AdminSiteController {

    private final SiteSettings settings;

    /** 谁都能看的那几样 */
    @GetMapping("/site")
    public ResponseEntity<ResultFormat> open() {
        return ResultResponse.success(settings.open());
    }

    @GetMapping("/admin/settings/site")
    @PreAuthorize("hasAnyAuthority('system:site:any')")
    public ResponseEntity<ResultFormat> get() {
        return ResultResponse.success(settings.view());
    }

    @Logged(AdminActionEnum.SITE_SAVE)
    @PutMapping("/admin/settings/site")
    @PreAuthorize("hasAnyAuthority('system:site:any')")
    public ResponseEntity<ResultFormat> save(@Validated @RequestBody SiteSettingDTO dto) {
        settings.save(dto, SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(settings.view());
    }
}
