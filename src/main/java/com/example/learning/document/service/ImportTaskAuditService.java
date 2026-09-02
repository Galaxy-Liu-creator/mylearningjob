package com.example.learning.document.service;

import com.example.learning.document.entity.ImportTaskAuditLog;
import com.example.learning.document.repository.ImportTaskAuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ImportTaskAuditService {
    private final ImportTaskAuditLogRepository repository;

    /**
     * 审计与业务变更同事务。
     *
     * 不可改回 {@code REQUIRES_NEW}：V11 给 import_task_audit_log.task_id 加了指向
     * document_import_task 的外键，而调用方（创建/解析/发布）在外层事务里刚更新过该行、持有 X 锁。
     * 新事务插审计行时外键检查需要同一行的 S 锁，会被自己的外层事务挡住直到 1205 锁等待超时，
     * 导致整个导入功能不可用（2026-09-01 实测）。且被回滚的任务本就不该留下审计行。
     * 回归用例见 ImportTaskAuditPropagationIntegrationTest。
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(Long taskId, Long actorId, String action, String before, String after, String clientIp) {
        ImportTaskAuditLog log = new ImportTaskAuditLog();
        log.setTaskId(taskId);
        log.setActorUserId(actorId);
        log.setAction(action);
        log.setBeforeSummary(limit(before));
        log.setAfterSummary(limit(after));
        log.setClientIp(clientIp);
        repository.save(log);
    }

    private String limit(String value) {
        if (value == null) return null;
        return value.length() <= 2000 ? value : value.substring(0, 2000);
    }
}
