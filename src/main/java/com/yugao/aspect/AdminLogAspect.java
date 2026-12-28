package com.yugao.aspect;

import com.yugao.service.business.moderation.AdminLogService;
import com.yugao.service.business.moderation.AdminNote;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/** 管理操作做成功了才记。没有权限的、出错的都到不了记录那一步。 */
@Aspect
@Component
@RequiredArgsConstructor
public class AdminLogAspect {

    private final AdminLogService logs;

    @Around("@annotation(logged)")
    public Object record(ProceedingJoinPoint call, Logged logged) throws Throwable {
        AdminNote note = AdminNote.open();
        try {
            Object result = call.proceed();
            logs.write(SecurityUtils.getLoginUserId(), logged.value(), note);
            return result;
        } finally {
            AdminNote.close();
        }
    }
}
