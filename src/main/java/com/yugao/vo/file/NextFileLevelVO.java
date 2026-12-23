package com.yugao.vo.file;

import lombok.Data;

/** 下一个能传更大文件的等级 */
@Data
public class NextFileLevelVO {

    private String name;
    private Long fileMb;
    /** 还差多少经验 */
    private Long exp;
}
