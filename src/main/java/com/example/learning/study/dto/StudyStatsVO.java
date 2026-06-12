package com.example.learning.study.dto;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * 契约 4.7：StudyStatsVO（@Cacheable 使用 JDK 序列化，需 implements Serializable）
 */
public record StudyStatsVO(long totalAnswered, long totalCorrect, double accuracy,
                           long todayAnswered, int streakDays, long favoriteCount,
                           long wrongCount, List<DailyStat> daily) implements Serializable {

    /** daily: { date: "2026-06-11", count, correct }，近30天缺日补0 */
    public record DailyStat(LocalDate date, long count, long correct) implements Serializable {
    }
}
