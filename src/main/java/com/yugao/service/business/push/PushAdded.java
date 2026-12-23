package com.yugao.service.business.push;



/** 给一个人推送一条。text 按对方的语言选。 */
public record PushAdded(Long userId, String zhTitle, String enTitle, String body, String url, String tag) {}
