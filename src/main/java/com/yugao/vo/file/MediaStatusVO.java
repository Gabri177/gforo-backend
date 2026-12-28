package com.yugao.vo.file;

import java.util.Date;
import java.util.List;

/**
 * 压图片和视频的情况，站长在后台看。
 * @param alive   压缩的容器开着没有。problem 是它干不了的原因：disk 硬盘快满了，folder 文件夹没有权限
 * @param waiting 新传的还有多少个在等
 */
public record MediaStatusVO(boolean alive, String problem, List<Now> now, long waiting, Older older,
                            Saved pictures, Saved videos, long failedCount, List<Failed> failed) {

    public record Now(String fileKey, String name, boolean image, long size, int percent) {}

    /** 以前传的。left 是还有多少个没压过，total 是开始时一共多少个 */
    public record Older(boolean on, long left, long total) {}

    /** 压过 count 个，原来一共 before 字节，现在 after 字节 */
    public record Saved(boolean image, long count, long before, long after) {}

    public record Failed(String fileKey, String name, boolean image, long size, String note, Date time) {}
}
