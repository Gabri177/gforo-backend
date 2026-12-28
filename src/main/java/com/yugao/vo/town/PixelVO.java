package com.yugao.vo.town;

import com.yugao.vo.user.SimpleUserVO;

import java.util.Date;

/** 这个点最后是谁、什么时候画的。user 是 null 就是已经注销了。 */
public record PixelVO(SimpleUserVO user, Date createTime) {
}
