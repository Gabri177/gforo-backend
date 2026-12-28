package com.yugao.vo.town;

import com.yugao.mapper.town.CanvasMapper.Picture;

import java.util.List;

/** 一张画布。pixels 是 base64，一个字节放两个点，前一个点在高四位。finished 是前几个月画完的。 */
public record CanvasVO(Long id, String season, long version, long painted, String pixels, List<Picture> finished) {
}
