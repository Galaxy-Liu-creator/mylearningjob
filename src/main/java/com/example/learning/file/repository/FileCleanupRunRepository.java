package com.example.learning.file.repository;

import com.example.learning.file.entity.FileCleanupRun;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FileCleanupRunRepository extends JpaRepository<FileCleanupRun, Long> {
    List<FileCleanupRun> findByOrderByStartedAtDescIdDesc(Pageable pageable);
}
