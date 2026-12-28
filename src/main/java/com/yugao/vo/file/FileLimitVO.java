package com.yugao.vo.file;

/** 这个人现在能传多大的，单位都是字节。quota 是一共能存多少，next 是再升到哪一级会变大 */
public record FileLimitVO(long image, long file, long used, long quota, Next next) {

    /** 三样各看各的，已经最大了就是 null */
    public record Next(NextLevelVO image, NextLevelVO file, NextLevelVO space) {
    }
}
