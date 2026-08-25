package com.example.learning.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 开发种子账号凭据只能由本地环境变量提供。 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.bootstrap.demo")
public class DemoDataProperties {
    private String adminPassword;
    private String studentPassword;
}
