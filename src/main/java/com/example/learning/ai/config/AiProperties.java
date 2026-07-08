package com.example.learning.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * AI服务配置属性
 */
@Configuration
@ConfigurationProperties(prefix = "app.ai")
@Getter
@Setter
public class AiProperties {

    /**
     * AI API基础URL
     */
    private String baseUrl;

    /**
     * API密钥
     */
    private String apiKey;

    /**
     * 使用的模型名称
     */
    private String model;

    /**
     * 请求 User-Agent：部分中转站「渠道」按客户端 UA 做白名单限制。
     * 设为固定值后，在中转站后台把该 UA 加入允许列表即可放行（或关闭客户端限制）。
     */
    private String userAgent = "EliteAcademy/1.0";

    /**
     * Anthropic API 版本头（anthropic-version）。
     */
    private String anthropicVersion = "2023-06-01";

    /**
     * Anthropic beta 特性头（anthropic-beta）。该中转站强制启用 1M 上下文，
     * 缺此头会返回 400「1m 上下文已经全量可用，请启用 1m 上下文后重试」。
     */
    private String anthropicBeta = "context-1m-2025-08-07";

    /**
     * 超时时间（毫秒），长文档AI抽取耗时较久，默认5分钟
     */
    private Integer timeout = 300000;
}
