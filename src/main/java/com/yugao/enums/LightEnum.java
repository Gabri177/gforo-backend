package com.yugao.enums;

/** 一张图片、一个视频压到哪一步了。名字存进数据库，也直接给前端。 */
public enum LightEnum {
    /** 没压过：不是图片和视频，或者压缩关着的时候传的 */
    NONE,
    /** 刚传上来，等着压 */
    WAITING,
    /** 以前的文件，排在新传的后面 */
    OLDER,
    /** 换成小的了，原来的还留几个小时，给正在看、正在下载的人 */
    SWITCHED,
    /** 原来的也删了 */
    LIGHT,
    /** 原来的就很小，不用换 */
    KEPT,
    /** 没压成，还是放原来的 */
    FAILED;

    public boolean isWaiting() {
        return this == WAITING || this == OLDER;
    }
}
