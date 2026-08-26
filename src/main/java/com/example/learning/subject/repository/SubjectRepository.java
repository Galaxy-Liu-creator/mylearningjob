package com.example.learning.subject.repository;

import com.example.learning.subject.entity.Subject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 学科Repository
 */
@Repository
public interface SubjectRepository extends JpaRepository<Subject, Long> {

    /**
     * 查询所有启用的学科，按排序序号
     */
    List<Subject> findByStatusOrderBySort(Integer status);

    boolean existsByCoverUrlAndIdNot(String coverUrl, Long id);
}
