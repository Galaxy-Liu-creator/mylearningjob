package com.example.learning.question.repository;

import com.example.learning.question.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findAllByOrderBySortAscIdAsc();

    List<Category> findByParentId(Long parentId);

    boolean existsByParentId(Long parentId);

    Optional<Category> findFirstByName(String name);

    Optional<Category> findFirstByNameAndParentIdIsNull(String name);

    Optional<Category> findFirstByNameAndParentId(String name, Long parentId);

    Optional<Category> findFirstBySubjectIdAndParentIdIsNull(Long subjectId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Category c where c.subjectId=:subjectId and c.parentId is null")
    Optional<Category> findRootForUpdate(@org.springframework.data.repository.query.Param("subjectId") Long subjectId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Category c where c.subjectId is null and c.parentId is null and c.name=:name")
    List<Category> findLegacyRootsForUpdate(@org.springframework.data.repository.query.Param("name") String name);

    List<Category> findBySubjectId(Long subjectId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Category c where c.id = :id")
    Optional<Category> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Category c where c.parentId=:parentId and c.name=:name")
    Optional<Category> findChildForUpdate(@org.springframework.data.repository.query.Param("name") String name,
                                        @org.springframework.data.repository.query.Param("parentId") Long parentId);
}
