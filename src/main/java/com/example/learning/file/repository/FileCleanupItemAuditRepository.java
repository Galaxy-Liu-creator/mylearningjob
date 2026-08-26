package com.example.learning.file.repository;

import com.example.learning.file.entity.FileCleanupItemAudit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FileCleanupItemAuditRepository extends JpaRepository<FileCleanupItemAudit, Long> {
    List<FileCleanupItemAudit> findByRunIdOrderByIdAsc(Long runId, Pageable pageable);
}
