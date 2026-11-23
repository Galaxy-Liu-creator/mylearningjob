package com.example.learning.study.dto;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * 契约 4.7：StudyStatsVO（@Cacheable 使用 JDK 序列化，需 implements Serializable）
 * 纳入讲义阅读学习记录：totalResourcesRead / todayResourcesRead / totalReadSeconds 与每日 resourceCount。
 */
public record StudyStatsVO(long totalAnswered, long totalCorrect, double accuracy,
                           long todayAnswered, int streakDays, long favoriteCount,
                           long wrongCount, long totalResourcesRead, long todayResourcesRead,
                           long totalReadSeconds, List<DailyStat> daily) implements Serializable {

    private static final long serialVersionUID = 2L;

    public StudyStatsVO(long totalAnswered, long totalCorrect, double accuracy,
                        long todayAnswered, int streakDays, long favoriteCount,
                        long wrongCount, List<DailyStat> daily) {
        this(totalAnswered, totalCorrect, accuracy, todayAnswered, streakDays, favoriteCount, wrongCount,
                0L, 0L, 0L, daily);
    }

    public StudyStatsVO withDaily(List<DailyStat> values) {
        return new StudyStatsVO(totalAnswered, totalCorrect, accuracy, todayAnswered, streakDays,
                favoriteCount, wrongCount, totalResourcesRead, todayResourcesRead, totalReadSeconds, values);
    }

    /** daily: { date: "2026-06-11", count, correct, resourceCount }，默认近30天；可请求1至366天，缺日补0 */
    public record DailyStat(LocalDate date, long count, long correct, long resourceCount) implements Serializable {

        private static final long serialVersionUID = 2L;

        public DailyStat(LocalDate date, long count, long correct) {
            this(date, count, correct, 0L);
        }
    }
}
