package com.yugao.vo.brick;

import java.util.List;

public record BrickLogPageVO(long totalRows, List<BrickLogVO> logs) {
}
