package com.yugao.domain.file;

import java.util.function.IntBinaryOperator;

/** 能传多大，三样都是 MB：一张图片、一个视频或文件、一共能存多少。空的就是没有写，不算数。 */
public record UploadSize(Integer imageMb, Integer fileMb, Integer spaceMb) {

    public static final UploadSize NONE = new UploadSize(null, null, null);

    /** 每一样都取大的。一个人有好几个称号时就是这样算的，所以升了级不会反而变少。 */
    public UploadSize orMore(UploadSize other) {
        return new UploadSize(merge(imageMb, other.imageMb, Math::max), merge(fileMb, other.fileMb, Math::max), merge(spaceMb, other.spaceMb, Math::max));
    }

    /** 每一样都不超过 most */
    public UploadSize atMost(UploadSize most) {
        return new UploadSize(merge(imageMb, most.imageMb, Math::min), merge(fileMb, most.fileMb, Math::min), merge(spaceMb, most.spaceMb, Math::min));
    }

    private static Integer merge(Integer one, Integer other, IntBinaryOperator pick) {
        return one == null ? other : other == null ? one : (Integer) pick.applyAsInt(one, other);
    }
}
