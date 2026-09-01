package com.example.learning.support;

import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * W0-B 真实事务基座：REQUIRED 内层异常即使被外层捕获，也会使共享事务 rollback-only。
 * W4 的 MSG-004 必须复用该事实选择 REQUIRES_NEW、移出事务或整体失败语义。
 */
@SpringBootTest(properties = {
        "app.jwt.secret=required-transaction-test-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false"
})
@Import(RequiredTransactionPropagationIntegrationTest.ProbeConfiguration.class)
class RequiredTransactionPropagationIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private CatchingOuterTransaction catchingOuterTransaction;

    @Autowired
    private UserRepository userRepository;

    @Test
    void requiredInnerFailureMarksTheCaughtOuterTransactionRollbackOnly() {
        String username = TestDataNames.username("required-rollback");

        assertThrows(UnexpectedRollbackException.class,
                () -> catchingOuterTransaction.persistThenCatchRequiredFailure(username));
        assertFalse(userRepository.existsByUsername(username),
                "rollback-only 事务不得遗留被内层保存的用户数据");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfiguration {

        @Bean
        RequiredFailureTransaction requiredFailureTransaction(UserRepository userRepository) {
            return new RequiredFailureTransaction(userRepository);
        }

        @Bean
        CatchingOuterTransaction catchingOuterTransaction(RequiredFailureTransaction requiredFailureTransaction) {
            return new CatchingOuterTransaction(requiredFailureTransaction);
        }
    }

    static class CatchingOuterTransaction {
        private final RequiredFailureTransaction inner;

        CatchingOuterTransaction(RequiredFailureTransaction inner) {
            this.inner = inner;
        }

        @Transactional
        public void persistThenCatchRequiredFailure(String username) {
            try {
                inner.persistThenFail(username);
            } catch (IllegalStateException expected) {
                // 业务层若试图以 catch 实现“不阻断”，提交时仍会抛 UnexpectedRollbackException。
            }
        }
    }

    static class RequiredFailureTransaction {
        private final UserRepository userRepository;

        RequiredFailureTransaction(UserRepository userRepository) {
            this.userRepository = userRepository;
        }

        @Transactional
        public void persistThenFail(String username) {
            User user = TestPrincipals.persistedUser(username, "ROLE_USER");
            userRepository.saveAndFlush(user);
            throw new IllegalStateException("inner REQUIRED failure");
        }
    }
}
