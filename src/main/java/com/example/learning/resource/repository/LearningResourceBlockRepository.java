package com.example.learning.resource.repository;

import com.example.learning.resource.entity.LearningResourceBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 学习资源知识板块Repository
 */
@Repository
public interface LearningResourceBlockRepository extends JpaRepository<LearningResourceBlock, Long> {

    /**
     * 根据资源ID查询所有板块
     */
    List<LearningResourceBlock> findByResourceIdOrderBySort(Long resourceId);

    /**
     * 删除资源的所有板块
     */
    void deleteByResourceId(Long resourceId);

    long countByResourceId(Long resourceId);
}
