package com.example.learning.document.service;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.document.repository.ImportTaskAuditLogRepository;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestDataNames;
import com.example.learning.support.TestPrincipals;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 回归：导入审计必须与业务变更同事务。
 *
 * 缺陷背景（2026-09-01 实测）：ImportTaskAuditService.record 原本标注
 * {@code Propagation.REQUIRES_NEW}，而 V11 给 import_task_audit_log.task_id 加了指向
 * document_import_task 的外键。于是任何持有该 task 行 X 锁的外层事务（创建、解析、发布都会）
 * 在调用审计时，内层新事务要为外键检查取同一行的 S 锁 —— 被自己的外层事务挡住，
 * 直到 innodb_lock_wait_timeout（默认 50s）报 1205，请求返回 500。
 *
 * 实测证据：data_lock_waits 显示 waiter 等待 blocker 持有的
 * document_import_task RECORD X,REC_NOT_GAP 锁，两者是同一个 HTTP 请求的两条连接。
 * 后果是导入功能自 V11 上线起完全不可用。
 *
 * REQUIRES_NEW 与该外键在语义上本就矛盾：被回滚掉的任务不可能有合法的审计行。
 * 本用例锁定「同事务」这一契约，防止日后被改回 REQUIRES_NEW。
 */
@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false"
})
class ImportTaskAuditPropagationIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private DocumentImportTaskRepository taskRepository;
    @Autowired
    private ImportTaskAuditLogRepository auditLogRepository;
    @Autowired
    private ImportTaskAuditService auditService;
    @Autowired
    private UserRepository userRepository;

    @Test
    @Transactional
    void auditRecordJoinsTheBusinessTransactionInsteadOfDeadlockingOnTheForeignKey() {
        User actor = userRepository.saveAndFlush(
                TestPrincipals.persistedUser(TestDataNames.username("auditactor"), "ROLE_ADMIN"));

        DocumentImportTask task = new DocumentImportTask();
        task.setOwnerUserId(actor.getId());
        task.setFileName("propagation-regression.pdf");
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.UPLOADED);
        DocumentImportTask saved = taskRepository.saveAndFlush(task);

        // saveAndFlush 已把 INSERT 推到连接上，外层事务此刻持有该行的 X 锁。
        // 若 record() 再开新事务，外键检查会永久等待本事务 —— 正是缺陷现场。
        auditService.record(saved.getId(), actor.getId(), "CREATE", null, "UPLOADED", null);

        long recorded = auditLogRepository.findAll().stream()
                .filter(log -> saved.getId().equals(log.getTaskId()))
                .count();
        assertEquals(1, recorded, "审计行应与业务变更同事务写入");
    }
}
