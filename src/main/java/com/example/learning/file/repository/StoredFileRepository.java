package com.example.learning.file.repository;

import com.example.learning.file.entity.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;

public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {

    @Query("select coalesce(sum(f.sizeBytes), 0) from StoredFile f where f.ownerUserId = :ownerId " +
            "and f.createdAt >= :since and f.status <> com.example.learning.file.entity.StoredFile.Status.DELETED")
    long sumUploadedSince(@Param("ownerId") Long ownerId, @Param("since") LocalDateTime since);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from StoredFile f where f.id = :id")
    Optional<StoredFile> findByIdForUpdate(@Param("id") Long id);

    @Query("select f from StoredFile f where f.status in :statuses and f.expiresAt < :before " +
            "and (:lastExpiresAt is null or f.expiresAt > :lastExpiresAt " +
            "or (f.expiresAt = :lastExpiresAt and f.id > :lastId)) order by f.expiresAt asc, f.id asc")
    List<StoredFile> findNextExpired(@Param("statuses") List<StoredFile.Status> statuses,
                                      @Param("before") LocalDateTime before,
                                      @Param("lastExpiresAt") LocalDateTime lastExpiresAt,
                                      @Param("lastId") Long lastId,
                                      Pageable pageable);
}
