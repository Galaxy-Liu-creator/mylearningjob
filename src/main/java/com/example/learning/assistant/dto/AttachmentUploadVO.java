package com.example.learning.assistant.dto;

/**
 * AI 助教附件上传结果。
 * kind：image（作为视觉输入交给模型）/ document（服务端抽取文本拼入提示词）。
 */
public record AttachmentUploadVO(Long id, String url, String name, String kind, long size) {
}
