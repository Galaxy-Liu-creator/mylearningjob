package com.example.learning.study.dto;

import java.time.LocalDateTime;

/**
 * 错题本「按套题分组」汇总项。
 * taskId 为 null 表示「散题」（未归入任何已发布套题的题目）。
 */
public record WrongSetGroupVO(Long taskId, String name, long wrongCount, LocalDateTime lastWrongAt) {
}
