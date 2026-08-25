package com.example.learning.file.repository;

import com.example.learning.file.entity.FileCleanupControl;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FileCleanupControlRepository extends JpaRepository<FileCleanupControl, Byte> {
}
