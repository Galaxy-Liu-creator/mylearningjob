package com.example.learning.file.repository;

import com.example.learning.file.entity.FileCleanupItemAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FileCleanupItemAuditRepository extends JpaRepository<FileCleanupItemAudit, Long> {
}
