package com.example.learning.security.http;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SEC-007：授权链以 {@code denyAll()} 收尾后，容器级 ERROR 转发仍必须能到达 BasicErrorController。
 *
 * <p>Spring Boot 默认让 springSecurityFilterChain 作用于 REQUEST/ASYNC/ERROR 三种 dispatcher。
 * 过滤器抛出的异常（例如 {@code JwtAuthenticationFilter} 中 Redis/DB 访问失败）会被容器转发到
 * {@code /error}，该转发会重新进入过滤链。若不显式放行 ERROR dispatch，真实的 500 会被
 * {@code denyAll()} 改写成 401/403，把基础设施故障伪装成鉴权失败。</p>
 *
 * <p>本用例必须使用真实 Servlet 容器：MockMvc 不执行容器的 ERROR 转发，结构上无法覆盖该路径。</p>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.jwt.secret=error-dispatch-security-integration-test-key-at-least-32-bytes",
                "app.security.password.pwned-check-enabled=false"
        })
class ErrorDispatchSecurityIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    /** 仅本测试使用：让过滤器在 REQUEST 阶段抛出，以模拟 Redis/DB 故障穿出过滤链。 */
    static final String TRIGGER_HEADER = "X-Simulated-Infrastructure-Failure";

    @Value("${local.server.port}")
    private int port;

    @TestConfiguration
    static class SimulatedFilterFailureConfiguration {

        @Bean
        FilterRegistrationBean<Filter> simulatedInfrastructureFailureFilter() {
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
            registration.setFilter((request, response, chain) -> {
                // 只在原始请求阶段抛出；ERROR 转发阶段必须放行，否则会陷入转发循环。
                if (request.getDispatcherType() == DispatcherType.REQUEST
                        && "true".equals(((HttpServletRequest) request).getHeader(TRIGGER_HEADER))) {
                    throw new IllegalStateException("simulated infrastructure failure inside a servlet filter");
                }
                chain.doFilter(request, response);
            });
            registration.addUrlPatterns("/*");
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return registration;
        }
    }

    @Test
    void filterFailureSurfacesAsServerErrorInsteadOfAuthenticationFailure() throws Exception {
        HttpResponse<String> response = send(request -> request.header(TRIGGER_HEADER, "true"));

        assertEquals(500, response.statusCode(),
                "过滤器抛出的基础设施故障必须仍以 500 返回；401/403 说明 ERROR 转发被 denyAll() 拦截");
    }

    @Test
    void defaultDenyStillAppliesToUndeclaredPathsOnNormalRequests() throws Exception {
        HttpResponse<String> response = send(request -> request);

        assertEquals(401, response.statusCode(),
                "放行 ERROR dispatch 不得放宽普通请求的默认拒绝");
    }

    private HttpResponse<String> send(java.util.function.UnaryOperator<HttpRequest.Builder> customizer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/not-an-application-endpoint"))
                .GET();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(customizer.apply(builder).build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
