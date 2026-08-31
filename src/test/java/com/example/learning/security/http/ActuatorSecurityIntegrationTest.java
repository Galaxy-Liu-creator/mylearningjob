package com.example.learning.security.http;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * OPS-001/SEC-007：Actuator 暴露与默认拒绝必须由真实过滤链验证。
 *
 * <p>{@code @AutoConfigureMetrics} 不可省略。Spring Boot 的测试上下文默认注入
 * {@code management.defaults.metrics.export.enabled=false}（属性源名为 {@code test}），
 * 使 {@code PrometheusMetricsExportAutoConfiguration} 的
 * {@code @ConditionalOnEnabledMetricsExport} 不匹配——容器里不会有 PrometheusMeterRegistry，
 * {@code /actuator/prometheus} 随之返回 404。该默认值只存在于测试上下文，生产不受影响；
 * 因此这里必须显式开启导出，否则本用例验证不到真实的抓取端点。</p>
 */
@SpringBootTest(properties = {
        "app.jwt.secret=actuator-security-integration-test-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false"
})
@AutoConfigureMetrics
@AutoConfigureMockMvc
class ActuatorSecurityIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthProbeRemainsAvailableWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void prometheusEndpointRejectsAnonymousRequests() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void prometheusEndpointRejectsRegularUsers() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void prometheusEndpointIsAvailableToAdministrators() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_memory_used")));
    }

    @Test
    void undeclaredPathsAreRejectedByDefault() throws Exception {
        mockMvc.perform(get("/not-an-application-endpoint"))
                .andExpect(status().isUnauthorized());
    }
}
