package com.example.learning.review.service;

/**
 * SM-2 间隔重复算法（SuperMemo-2）纯函数实现。
 *
 * <ul>
 *   <li>quality &lt; 3：重置 repetition=0、间隔 1 天（明天再复习）；</li>
 *   <li>quality ≥ 3：repetition+1，间隔序列 1 → 6 → round(上次间隔 × 新EF)；</li>
 *   <li>EF（易记因子）随评分调整，下限 1.3；quality 越界钳制到 [0,5]。</li>
 * </ul>
 */
public final class Sm2 {

    private Sm2() {
    }

    /** 一次评分后的新调度参数 */
    public record Result(double easeFactor, int intervalDays, int repetition) {}

    public static Result apply(double ef, int intervalDays, int repetition, int quality) {
        int q = Math.max(0, Math.min(5, quality));
        double newEf = Math.max(1.3, ef + 0.1 - (5 - q) * (0.08 + (5 - q) * 0.02));
        if (q < 3) {
            return new Result(newEf, 1, 0);
        }
        int rep = repetition + 1;
        int interval = switch (rep) {
            case 1 -> 1;
            case 2 -> 6;
            default -> (int) Math.round(intervalDays * newEf);
        };
        return new Result(newEf, interval, rep);
    }
}
