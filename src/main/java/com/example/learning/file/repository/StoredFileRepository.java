package com.example.learning.file.repository;

import com.example.learning.file.entity.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {

    @Query("select coalesce(sum(f.sizeBytes), 0) from StoredFile f where f.ownerUserId = :ownerId " +
            "and f.createdAt >= :since and f.status <> com.example.learning.file.entity.StoredFile.Status.DELETED")
    long sumUploadedSince(@Param("ownerId") Long ownerId, @Param("since") LocalDateTime since);

    List<StoredFile> findTop200ByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(
            List<StoredFile.Status> statuses, LocalDateTime before);
}
