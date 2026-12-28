package com.yugao.vo.file;

/**
 * 一个文件现在是什么样，谁都能看。换成小的以后，页面靠它知道。
 * @param version  现在是哪一份，拼在网址后面 ?v=，这样看到一半也不会换掉。原来的那一份是 0
 * @param pending  还在压，过一会儿再来问
 * @param percent  压到百分之几，还没轮到是 0
 * @param playable 是不是哪儿都能放
 */
public record FileStateVO(String fileKey, String version, boolean pending, int percent, boolean playable, boolean poster,
                          String name, long size, Integer width, Integer height, Integer seconds) {
}
