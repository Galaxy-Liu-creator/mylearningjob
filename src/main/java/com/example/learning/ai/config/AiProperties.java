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
    private String baseUrl = "https://api.river.ai/v1";

    /**
     * API密钥
     */
    private String apiKey = "";

    /**
     * 使用的模型名称
     */
    private String model = "deepseek-ai/DeepSeek-V4.1-Flash-1017";

    /**
     * 请求 User-Agent：部分中转站「渠道」按客户端 UA 做白名单限制。
     * 设为固定值后，在中转站后台把该 UA 加入允许列表即可放行（或关闭客户端限制）。
     */
    private String userAgent = "EliteAcademy/1.0";

    /**
     * 超时时间（毫秒），长文档AI抽取耗时较久，默认5分钟
     */
    private Integer timeout = 300000;

    /**
     * 分块抽取的并发上限（即 aiChunkExecutor 线程数）。
     * 按 River 账户的实际并发额度配置。
     */
    private Integer extractConcurrency = 4;

    /**
     * 个人 AI 密钥加密密钥（可选；留空时由 AppProperties.jwt.secret 域分离派生 256-bit AES 密钥）。
     */
    private String keyEncryptionSecret = "";

    /**
     * 是否允许访问内网/回环地址（默认 false 阻断 SSRF；仅本地 HTTP 测试可显式开启）。
     */
    private boolean allowPrivateUrls = false;
}
