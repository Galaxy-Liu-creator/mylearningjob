package com.example.learning;

import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false"
})
class LearningApplicationTests extends AbstractMySqlRedisIntegrationTest {

    @Test
    void contextLoads() {
    }

}
