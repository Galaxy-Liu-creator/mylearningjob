package com.example.learning.review.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SM-2 纯函数单元测试：间隔序列 / 低分重置 / EF 下限 / quality 越界钳制。
 */
class Sm2Test {

    private static final double EPS = 1e-9;

    @Test
    void quality5_threeStreak_intervals_1_6_thenRoundOfIntervalTimesEf() {
        // 第一次复习：rep 0→1，间隔固定 1 天，EF 2.5→2.6
        Sm2.Result r1 = Sm2.apply(2.5, 0, 0, 5);
        assertEquals(1, r1.intervalDays());
        assertEquals(1, r1.repetition());
        assertEquals(2.6, r1.easeFactor(), EPS);

        // 第二次复习：rep 1→2，间隔固定 6 天，EF 2.6→2.7
        Sm2.Result r2 = Sm2.apply(r1.easeFactor(), r1.intervalDays(), r1.repetition(), 5);
        assertEquals(6, r2.intervalDays());
        assertEquals(2, r2.repetition());
        assertEquals(2.7, r2.easeFactor(), EPS);

        // 第三次复习：rep 2→3，间隔 = round(6 * 新EF 2.8) = 17
        Sm2.Result r3 = Sm2.apply(r2.easeFactor(), r2.intervalDays(), r2.repetition(), 5);
        assertEquals(17, r3.intervalDays());
        assertEquals(3, r3.repetition());
        assertEquals(2.8, r3.easeFactor(), EPS);
    }

    @Test
    void quality1_resetsRepetitionAndInterval() {
        Sm2.Result result = Sm2.apply(2.5, 30, 4, 1);

        assertEquals(1, result.intervalDays());
        assertEquals(0, result.repetition());
        // EF 仍按公式衰减：2.5 + 0.1 - 4*(0.08 + 4*0.02) = 1.96
        assertEquals(1.96, result.easeFactor(), EPS);
    }

    @Test
    void easeFactor_neverDropsBelow1_3() {
        Sm2.Result result = Sm2.apply(1.3, 10, 3, 0);

        assertEquals(1.3, result.easeFactor(), EPS);
        assertEquals(1, result.intervalDays());
        assertEquals(0, result.repetition());
    }

    @Test
    void quality_isClampedToRange0To5() {
        // 越上界：按 5 处理
        Sm2.Result high = Sm2.apply(2.5, 0, 0, 9);
        Sm2.Result q5 = Sm2.apply(2.5, 0, 0, 5);
        assertEquals(q5, high);

        // 越下界：按 0 处理
        Sm2.Result low = Sm2.apply(2.5, 10, 3, -3);
        Sm2.Result q0 = Sm2.apply(2.5, 10, 3, 0);
        assertEquals(q0, low);
    }
}
