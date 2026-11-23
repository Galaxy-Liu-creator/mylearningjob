package com.example.learning.document.repository;

import com.example.learning.document.entity.DocumentImportAsset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface DocumentImportAssetRepository extends JpaRepository<DocumentImportAsset, Long> {

    List<DocumentImportAsset> findByTaskIdOrderByIdAsc(Long taskId);

    Optional<DocumentImportAsset> findFirstByStoredFileId(Long storedFileId);

    boolean existsByStoredFileId(Long storedFileId);

    @Transactional
    void deleteByTaskId(Long taskId);
}
