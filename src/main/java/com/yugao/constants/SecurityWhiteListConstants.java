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
            "/api/site", // 网站自己的网址，和几天能改一次用户名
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
            "/api/reaction/*", // 帖子里各层收到的表情
            "/api/post/summary/*", // 省流总结谁都能看，写要登录
            "/api/board/follow/*", // 板块有多少人关注
            "/api/play/debate/*", // 辩论现在几比几
            "/api/brick/tips/*", // 帖子里各层收到的砖
            "/api/comment/search", // 搜楼里的回复
            "/api/topic", // 热门话题和按名字找话题
            "/api/topic/info",
            "/api/comment/location/*", // 一条回复在第几页，分享的链接要用
            "/api/board/category", // 板块的大分类
            "/api/community/page/*", // 社区规则和隐私说明
            "/api/comment/short/*", // 飘过去的短回复
            "/api/treasure", // 今天还有几块金砖没挖到，不说在哪里
            "/api/watching", // 网站的服务器报有几个人在看，别的地方发来的不收
            "/api/town", // 小镇的城市和天气
            "/api/town/memories",
            "/api/town/canvas",
            "/api/town/canvas/of/*",
            "/api/town/canvas/stream",
            "/api/town/canvas/pixel/*/*", // 一个点是谁画的。画是另一个网址，要登录
            "/api/play/relay/*/candidates", // 故事接龙这一轮大家写的
            "/api/play/challenge/*/teams", // 组队打卡的各队
            "/api/file/raw/*", // 帖子里的图片和文件，知道网址就能看
            "/api/file/state", // 这些视频压好了没有
            "/api/mcp", // agent 用的，没登录时它自己告诉对方去哪里登录
            "/api/open/v1/openapi.json", // 开放接口的说明
            "/api/oauth/*", // 命令行和 agent 自己来登录，点头的是本人
            "/api/.well-known/*",
            "/api/.well-known/oauth-protected-resource/mcp",
            "/api/connect/ask/*", // 谁想连上。没登录只看得到是哪种程序
    };
}
