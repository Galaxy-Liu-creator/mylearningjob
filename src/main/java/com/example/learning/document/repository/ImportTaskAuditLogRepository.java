package com.example.learning.document.repository;

import com.example.learning.document.entity.ImportTaskAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ImportTaskAuditLogRepository extends JpaRepository<ImportTaskAuditLog, Long> {
    List<ImportTaskAuditLog> findByTaskIdOrderByCreatedAtDesc(Long taskId);
}
