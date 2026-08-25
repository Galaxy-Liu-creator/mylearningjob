package com.example.learning.file.repository;

import com.example.learning.file.entity.FileCleanupRun;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FileCleanupRunRepository extends JpaRepository<FileCleanupRun, Long> {
}
