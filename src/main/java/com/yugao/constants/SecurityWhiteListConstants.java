package com.yugao.constants;

public final class SecurityWhiteListConstants {
    public static final String[] URLS = {
            "/api/auth/login",
            "/api/auth/refresh-token",
            "/api/auth/forget-password/*",
            "/api/auth/google", // 能不能用谷歌登录
            "/api/auth/google/*",
            "/api/register",
            "/api/register/activate",
            "/api/captcha/**",
            "/api/board",
            "/api/post/detail/*", // 未登录状态下放行帖子查看的接口
            "/api/post/board/*", // 未登录状态下放行帖子查看的接口
            "/api/post/cards", // 正文里引用的帖子
            "/api/post/feed", // 首页帖子流允许匿名访问
            "/api/post/stream", // 有新帖时的推送，未登录也能收
            "/api/post/search", // 未登录状态下放行帖子查看的接口
            "/api/post/ranking/top-liked", // 首页点赞榜允许匿名访问
            "/api/title/exp-levels", // 经验称号进度信息允许匿名访问
            "/api/layout",
            "/api/statistics",
            "/api/board-proposal/list", // 未登录也能看大家想建什么板块
            "/api/brick/tips/*", // 帖子里各层收到的砖
            "/api/comment/search", // 搜楼里的回复
            "/api/topic", // 热门话题和按名字找话题
            "/api/topic/info",
            "/api/comment/location/*", // 一条回复在第几页，分享的链接要用
            "/api/board/category", // 板块的大分类
            "/api/community/page/*", // 社区规则和隐私说明
            "/api/file/raw/*", // 帖子里的图片和文件，知道网址就能看
    };
}
