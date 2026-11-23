package com.example.learning.resource.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 上报讲义阅读进度、有效时长与续读书签位置（单次心跳增量 0~300 秒，后端按自然日幂等累加）
 */
public record RecordResourceReadRequest(
        @Min(value = 0, message = "阅读时长不能为负数")
        @Max(value = 300, message = "单次上报时长不能超过 300 秒")
        Integer deltaSeconds,
        @Min(value = 0, message = "板块序号不能为负数")
        Integer lastBlockSort,
        Boolean opened,
        @DecimalMin(value = "0.0", message = "滚动进度不能小于 0")
        @DecimalMax(value = "1.0", message = "滚动进度不能大于 1")
        Double scrollRatio,
        Boolean completed,
        Boolean preserveBookmark
) {
    public RecordResourceReadRequest(Integer deltaSeconds, Integer lastBlockSort, Boolean opened) {
        this(deltaSeconds, lastBlockSort, opened, null, null, false);
    }
}
