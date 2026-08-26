package com.example.learning.file.repository;

import com.example.learning.file.entity.StoredFilePublicationAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StoredFilePublicationAuditRepository extends JpaRepository<StoredFilePublicationAudit, Long> {
    Optional<StoredFilePublicationAudit> findFirstByStoredFileIdOrderByCreatedAtDescIdDesc(Long storedFileId);
}
