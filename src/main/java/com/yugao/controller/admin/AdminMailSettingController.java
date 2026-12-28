package com.yugao.controller.admin;

import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.dto.system.TestMailDTO;
import com.yugao.dto.system.UpdateMailSettingDTO;
import com.yugao.exception.BusinessException;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.builder.EmailBuilder;
import com.yugao.service.business.system.MailSettingService;
import com.yugao.util.mail.MailClientUtil;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.system.MailTestResultVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/admin/settings/mail")
@RequiredArgsConstructor
@PreAuthorize("hasAnyAuthority('system:mail:any')")
public class AdminMailSettingController {

    private final MailSettingService mailSettingService;
    private final MailClientUtil mailClient;
    private final EmailBuilder emailBuilder;

    @GetMapping
    public ResponseEntity<ResultFormat> getSetting() {
        return ResultResponse.success(mailSettingService.getSetting());
    }

    @Logged(AdminActionEnum.MAIL_SAVE)
    @PutMapping
    public ResponseEntity<ResultFormat> updateSetting(@Validated @RequestBody UpdateMailSettingDTO dto) {
        mailSettingService.update(dto, SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(mailSettingService.getSetting());
    }

    /**
     * 用已保存的设置发送一封测试邮件，把失败原因告诉管理员
     */
    @PostMapping("/test")
    public ResponseEntity<ResultFormat> sendTestMail(@Validated @RequestBody TestMailDTO dto) {
        try {
            EmailBuilder.Mail mail = emailBuilder.test();
            mailClient.sendOrThrow(dto.getTo(), mail.subject(), mail.html(), true);
            return ResultResponse.success(new MailTestResultVO(true, null));
        } catch (BusinessException e) {
            throw e;
        } catch (MailAuthenticationException e) {
            log.warn("Test mail rejected: {}", e.getMessage());
            return ResultResponse.success(new MailTestResultVO(false,
                    "The mail server rejected the account or password."));
        } catch (Exception e) {
            log.warn("Test mail failed: {}", e.getMessage());
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            return ResultResponse.success(new MailTestResultVO(false, root.getMessage()));
        }
    }
}
