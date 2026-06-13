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
}
