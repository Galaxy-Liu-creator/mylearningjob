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

    @Transactional(propagation = Propagation.REQUIRES_NEW)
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
