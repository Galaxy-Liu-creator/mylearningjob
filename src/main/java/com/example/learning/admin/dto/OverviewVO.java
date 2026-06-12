package com.example.learning.admin.dto;

import java.io.Serializable;

/**
 * 契约 5.3.1：看板概览（@Cacheable 使用 JDK 序列化，需 implements Serializable）
 */
public record OverviewVO(long userCount, long questionCount, long todayActiveUsers,
                         long todayAnswerCount, long totalAnswerCount, double accuracy) implements Serializable {
}
