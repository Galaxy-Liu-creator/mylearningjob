package com.example.learning.resource.repository;

import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 学习资源Repository
 */
@Repository
public interface LearningResourceRepository extends JpaRepository<LearningResource, Long> {

    /**
     * 根据学科查询资源
     */
    List<LearningResource> findBySubjectIdAndStatusOrderByCreatedAtDesc(Long subjectId, ResourceStatus status);

    /**
     * 根据分类查询资源
     */
    List<LearningResource> findByCategoryIdAndStatusOrderByCreatedAtDesc(Long categoryId, ResourceStatus status);

    /**
     * 统计学科下的资源数量
     */
    long countBySubjectIdAndStatus(Long subjectId, ResourceStatus status);

    boolean existsByStoredFileId(Long storedFileId);

    boolean existsByCategoryId(Long categoryId);

    boolean existsByTaskId(Long taskId);
}
