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

    @org.springframework.data.jpa.repository.Query("select s from Subject s where lower(trim(s.name)) = :name")
    List<Subject> findByNormalizedName(@org.springframework.data.repository.query.Param("name") String name);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select s from Subject s where s.id=:id")
    java.util.Optional<Subject> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);
}
