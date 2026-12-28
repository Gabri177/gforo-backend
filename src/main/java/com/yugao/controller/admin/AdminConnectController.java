package com.yugao.controller.admin;

import com.yugao.aspect.Logged;
import com.yugao.dto.connect.ConnectSettingDTO;
import com.yugao.enums.AdminActionEnum;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.connect.ConnectSettings;
import com.yugao.service.business.connect.Connections;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/settings/connect")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('system:connect:any')")
public class AdminConnectController {

    private final ConnectSettings settings;
    private final Connections connections;

    @GetMapping
    public ResponseEntity<ResultFormat> get() {
        return ResultResponse.success(settings.view());
    }

    /** 改短了马上生效，不等定时任务。 */
    @Logged(AdminActionEnum.CONNECT_SAVE)
    @PutMapping
    public ResponseEntity<ResultFormat> save(@Validated @RequestBody ConnectSettingDTO dto) {
        settings.save(dto, SecurityUtils.mustGetLoginUserId());
        connections.lapse();
        return ResultResponse.success(settings.view());
    }
}
