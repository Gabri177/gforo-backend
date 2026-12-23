package com.yugao.vo.file;

/** 这个人现在能传多大的，单位都是字节。next 是再升到哪一级会变大，已经最大了就是 null */
public record FileLimitVO(long image, long file, long used, long quota, NextFileLevelVO next) {
}
