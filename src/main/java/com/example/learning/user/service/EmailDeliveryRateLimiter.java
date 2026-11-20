package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.security.RedisRateLimitCounterStore;
import com.example.learning.security.SecurityRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

/** Shared by every SMTP purpose, so changing endpoint does not bypass budgets. */
@Component
public class EmailDeliveryRateLimiter {
    private final RedisRateLimitCounterStore counters;
    private final SecurityRateLimiter failures;
    private final long hourly;
    private final long daily;
    private final long globalDaily;

    public EmailDeliveryRateLimiter(RedisRateLimitCounterStore counters, SecurityRateLimiter failures,
            @Value("${app.mail.limits.per-address-hour:5}") long hourly,
            @Value("${app.mail.limits.per-address-day:10}") long daily,
            @Value("${app.mail.limits.global-day:500}") long globalDaily) {
        if (hourly < 1 || daily < 1 || globalDaily < 1) throw new IllegalArgumentException("邮件限额必须为正数");
        this.counters = counters;
        this.failures = failures;
        this.hourly = hourly;
        this.daily = daily;
        this.globalDaily = globalDaily;
    }

    public void consume(String address) {
        String digest = digest(EmailAddress.normalize(address));
        consume("address:hour:" + digest, hourly, Duration.ofHours(1));
        consume("address:day:" + digest, daily, Duration.ofDays(1));
        consume("global:day", globalDaily, Duration.ofDays(1));
    }

    private void consume(String suffix, long limit, Duration duration) {
        try {
            if (counters.incrementWithTtl("security:mail:" + suffix, duration) > limit) {
                throw failures.tooManyRequests("mail_delivery");
            }
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw failures.unavailable("mail_delivery", exception);
        }
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
