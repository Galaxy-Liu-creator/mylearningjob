package com.example.learning.support;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertNull;

/** 回归：前一测试设置的认证不能改变后一匿名测试的语义。 */
@ExtendWith(SecurityContextIsolationExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SecurityContextIsolationExtensionTest {

    @Test
    @Order(1)
    void installsAuthenticationThatMustNotEscapeThisTest() {
        TestPrincipals.authenticate(TestPrincipals.userA());
    }

    @Test
    @Order(2)
    void clearsAuthenticationBeforeTheFollowingTest() {
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
