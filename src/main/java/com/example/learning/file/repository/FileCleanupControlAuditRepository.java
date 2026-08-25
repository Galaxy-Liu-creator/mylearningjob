package com.example.learning.file.repository;

import com.example.learning.file.entity.FileCleanupControlAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FileCleanupControlAuditRepository extends JpaRepository<FileCleanupControlAudit, Long> {
}
