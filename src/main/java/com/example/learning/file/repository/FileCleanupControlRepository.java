package com.example.learning.file.repository;

import com.example.learning.file.entity.FileCleanupControl;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface FileCleanupControlRepository extends JpaRepository<FileCleanupControl, Byte> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from FileCleanupControl c where c.id = :id")
    Optional<FileCleanupControl> findByIdForUpdate(@Param("id") Byte id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update file_cleanup_control set lease_owner=:owner, lease_expires_at=:expiresAt, "
            + "lease_heartbeat_at=:now, version=version+1 where id=1 and enabled=1 and "
            + "(lease_owner is null or lease_expires_at <= :now)", nativeQuery = true)
    int tryAcquireLease(@Param("owner") String owner, @Param("now") LocalDateTime now,
                        @Param("expiresAt") LocalDateTime expiresAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update file_cleanup_control set lease_expires_at=:expiresAt, lease_heartbeat_at=:now, "
            + "version=version+1 where id=1 and enabled=1 and lease_owner=:owner "
            + "and lease_expires_at > :now", nativeQuery = true)
    int renewLease(@Param("owner") String owner, @Param("now") LocalDateTime now,
                   @Param("expiresAt") LocalDateTime expiresAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update file_cleanup_control set lease_owner=null, lease_expires_at=null, "
            + "lease_heartbeat_at=null, version=version+1 where id=1 and lease_owner=:owner", nativeQuery = true)
    int releaseLease(@Param("owner") String owner);

    @Query(value = "select count(*) from file_cleanup_control where id=1 and enabled=1 "
            + "and lease_owner=:owner and lease_expires_at > :now", nativeQuery = true)
    long countActiveLease(@Param("owner") String owner, @Param("now") LocalDateTime now);
}
