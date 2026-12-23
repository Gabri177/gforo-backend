package com.yugao.vo.brick;

/** @param earned 这次得到多少，今天已经签过就是 0 */
public record CheckInVO(int earned, int streak, long balance) {
}
