package com.yugao.service.business.brick;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BrickServiceTest {

    @Test
    void checkInGrowsByOneUpToTen() {
        assertEquals(5, BrickService.checkInAmount(1));
        assertEquals(9, BrickService.checkInAmount(5));
        assertEquals(10, BrickService.checkInAmount(6));
        assertEquals(10, BrickService.checkInAmount(400));
    }
}
