package com.example.learning.resource.repository;

import com.example.learning.resource.entity.LearningResourceAsset;
import com.example.learning.resource.entity.ResourceStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface LearningResourceAssetRepository extends JpaRepository<LearningResourceAsset, Long> {

    List<LearningResourceAsset> findByResourceId(Long resourceId);

    boolean existsByStoredFileId(Long storedFileId);

    @Query("""
            SELECT COUNT(a) > 0
            FROM LearningResourceAsset a
            JOIN LearningResource r ON r.id = a.resourceId
            WHERE a.storedFileId = :storedFileId AND r.status = :status
            """)
    boolean existsByStoredFileIdAndResourceStatus(@Param("storedFileId") Long storedFileId,
                                                  @Param("status") ResourceStatus status);

    @Transactional
    void deleteByResourceId(Long resourceId);
}
