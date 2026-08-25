package com.example.learning.file.repository;

import com.example.learning.file.entity.StoredFilePublicationAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoredFilePublicationAuditRepository extends JpaRepository<StoredFilePublicationAudit, Long> {
}
