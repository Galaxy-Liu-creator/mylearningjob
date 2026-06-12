package com.example.learning.document.entity;

/**
 * 导入任务状态枚举
 */
public enum TaskStatus {
    /** 已上传 */
    UPLOADED,
    /** 解析中 */
    PARSING,
    /** AI抽取中 */
    AI_EXTRACTING,
    /** 待审核 */
    REVIEWING,
    /** 已发布 */
    PUBLISHED,
    /** 失败 */
    FAILED
}
