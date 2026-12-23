package com.yugao.domain.proposal;

import lombok.Data;

/** 某个人给某个提议一共添了多少砖 */
@Data
public class ProposalBacking {
    private Long proposalId;
    private Long userId;
    private Integer amount;
}
