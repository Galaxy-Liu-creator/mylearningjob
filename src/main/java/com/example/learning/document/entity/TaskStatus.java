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
    /** 审核驳回，可保留原文件与预览重新提交。 */
    REJECTED,
    /** 已发布 */
    PUBLISHED,
    /** 已归档：保留任务与审计，仅允许受控查询 */
    ARCHIVED,
    /** 失败 */
    FAILED
}
