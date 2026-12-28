package com.yugao.aspect;

import com.yugao.enums.AdminActionEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 这个接口是管理操作，做成功了记一笔。动了谁、改了什么，由服务写进 {@link com.yugao.service.business.moderation.AdminNote}。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Logged {
    AdminActionEnum value();
}
