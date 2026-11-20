package com.example.learning.user.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Access keys are server-only configuration; never include them in responses or logs. */
@ConfigurationProperties("app.sms")
public record PnvsProperties(boolean enabled, String accessKeyId, String accessKeySecret,
        String signName, String templateCode, String schemeName,
        long perPhoneHour, long perPhoneDay, long perIpHour, long globalDay) {
    public PnvsProperties {
        if (perPhoneHour < 1 || perPhoneDay < 1 || perIpHour < 1 || globalDay < 1) {
            throw new IllegalArgumentException("短信发送限额必须为正数");
        }
        if (enabled && (blank(accessKeyId) || blank(accessKeySecret) || blank(signName)
                || blank(templateCode) || blank(schemeName) || schemeName.length() > 20)) {
            throw new IllegalArgumentException("启用短信注册前须填写 AccessKey、系统赠送签名、模板及20字内方案名");
        }
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    @Override
    public String toString() { return "PnvsProperties[enabled=" + enabled + ", credentials=REDACTED]"; }
}
