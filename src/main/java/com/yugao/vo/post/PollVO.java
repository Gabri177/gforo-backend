package com.yugao.vo.post;

import lombok.Data;
import java.util.Date;
import java.util.List;

@Data
public class PollVO {

    private boolean multiple;
    private Date deadline; // 空表示一直能投
    private boolean closed;
    private boolean voted; // 我投过了
    private long voters; // 几个人投了
    private List<Option> options;

    @Data
    public static class Option {
        private Long id;
        private String text;
        private Long votes; // 没投、也没结束时是空的：先自己选，再看别人的
        private boolean mine;
    }
}
