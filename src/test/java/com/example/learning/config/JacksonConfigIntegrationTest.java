package com.example.learning.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import me.paulschwarz.springdotenv.spring.DotenvApplicationInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 契约日期格式集成验证：LocalDateTime 统一序列化为 yyyy-MM-dd HH:mm:ss。
 * HTTP 层实际使用 Boot 4 自动装配的 Jackson 3 JsonMapper（customizer 叠加格式）；
 * Jackson 2 ObjectMapper 供显式注入方使用，两边格式必须一致。
 */
@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false"
})
@ContextConfiguration(initializers = DotenvApplicationInitializer.class)
class JacksonConfigIntegrationTest {

    private static final LocalDateTime TIME = LocalDateTime.of(2026, 7, 8, 9, 30, 12);

    /** HTTP JSON 转换器背后的 Jackson 3 mapper */
    @Autowired
    private JsonMapper jsonMapper;

    /** 代码显式注入使用的 Jackson 2 mapper */
    @Autowired
    private ObjectMapper objectMapper;

    record Sample(LocalDateTime time) {
    }

    @Test
    void jackson3_httpLayer_writesContractPattern() {
        String json = jsonMapper.writeValueAsString(new Sample(TIME));
        assertTrue(json.contains("\"2026-07-08 09:30:12\""), json);
    }

    @Test
    void jackson3_httpLayer_readsContractPattern() {
        Sample sample = jsonMapper.readValue("{\"time\":\"2026-07-08 09:30:12\"}", Sample.class);
        assertEquals(TIME, sample.time());
    }

    @Test
    void jackson2_injectedMapper_writesSamePattern() throws Exception {
        String json = objectMapper.writeValueAsString(new Sample(TIME));
        assertTrue(json.contains("\"2026-07-08 09:30:12\""), json);
    }
}
