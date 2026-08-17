package com.example.learning;

import me.paulschwarz.springdotenv.spring.DotenvApplicationInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;

/**
 * spring-dotenv 通过 SpringApplicationRunListener 注入 .env，@SpringBootTest 不走该监听器，
 * 需显式挂 DotenvApplicationInitializer 才能让测试上下文读到 .env（DB_PASSWORD 等）。
 */
@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false"
})
@ContextConfiguration(initializers = DotenvApplicationInitializer.class)
class LearningApplicationTests {

    @Test
    void contextLoads() {
    }

}
