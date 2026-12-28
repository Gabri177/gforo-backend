package com.yugao.config;

import com.yugao.controller.open.OpenErrors;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.security.TokenUser;
import com.yugao.util.security.SecurityUtils;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** 拿着令牌来的，只能走到开放接口那个包里的方法。不看网址，看真正要执行的是哪段代码，所以换什么写法都绕不过去。 */
public class OpenOnly implements HandlerInterceptor {

    private static final String PACKAGE = OpenErrors.class.getPackageName();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (request.getDispatcherType() != DispatcherType.ERROR && SecurityUtils.getLoginUser() instanceof TokenUser
                && !(handler instanceof HandlerMethod method && method.getBeanType().getPackageName().equals(PACKAGE)))
            throw new BusinessException(ResultCodeEnum.TOKEN_SCOPE);
        return true;
    }
}
