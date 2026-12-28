package com.yugao.vo.connect;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yugao.enums.ConnectRequestEnum;
import com.yugao.enums.TokenScopeEnum;

import java.util.Date;
import java.util.List;

/**
 * 授权页上要给人看的。没登录时只说是命令行还是 agent，电脑的名字和地址登录了才给。
 *
 * @param site     程序用自己的网址证明过身份，是哪个网站。名字谁都能冒充，这个不能
 * @param place    连好以后回到哪里
 * @param local    回到的就是这台电脑
 * @param near     和正在看这一页的人是同一个网络
 * @param wanted   对方想要的
 * @param scopes   先帮人选好的
 * @param extra    原来没有、这次想多要的
 * @param old      可以接着用的连接，最像的在前
 * @param continued 默认接着用哪一条，空的是新的一条
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AskVO(boolean cli, ConnectRequestEnum status, Date expireTime, String name, String code, String site, String place, Boolean local, String ip, Boolean near,
                    Date createTime, List<TokenScopeEnum> wanted, List<TokenScopeEnum> scopes, List<TokenScopeEnum> extra, List<Old> old, Long continued) {

    public record Old(Long id, String name, List<TokenScopeEnum> scopes, Date createTime, Date lastUsedTime, boolean ended) {
    }
}
