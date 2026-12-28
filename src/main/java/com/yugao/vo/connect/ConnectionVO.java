package com.yugao.vo.connect;

import com.yugao.enums.ConnectionEndEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.vo.token.TokenVO;

import java.util.Date;
import java.util.List;

/**
 * 给主人看的一条连接。cli 是命令行，不是就是 agent；program 是别人在代发的内容旁边看到的名字；place 是 agent 的主机名；
 * windowTime 是最近一次有另外的窗口也用这一条，没有就是空的。
 */
public record ConnectionVO(Long id, boolean cli, String name, String program, String place, List<TokenScopeEnum> scopes, Date createTime, Date approveTime,
                           Date approveBy, Date lastUsedTime, String lastUsedIp, Date windowTime, Date endTime, ConnectionEndEnum endReason, boolean renewable, List<TokenVO.Did> recent) {
}
