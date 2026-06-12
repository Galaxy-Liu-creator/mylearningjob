package com.example.learning.resource.entity;

/**
 * 学习资源状态枚举
 */
public enum ResourceStatus {
    /** 解析中 */
    PARSING,
    /** 待确认 */
    PENDING,
    /** 已发布 */
    PUBLISHED,
    /** 解析失败 */
    FAILED
}
