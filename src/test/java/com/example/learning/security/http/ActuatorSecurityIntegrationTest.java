package com.example.learning.security.http;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** OPS-001/SEC-007：Actuator 暴露与默认拒绝必须由真实过滤链验证。 */
@SpringBootTest(properties = {
        "app.jwt.secret=actuator-security-integration-test-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false"
})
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
