package com.example.learning.document.upload;

import com.example.learning.document.entity.TaskStatus;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;

public interface ImportUploadRepository extends JpaRepository<ImportUpload,Long>, JpaSpecificationExecutor<ImportUpload> {
    Optional<ImportUpload> findByIdAndOwnerUserId(Long id,Long owner);
    Optional<ImportUpload> findByOwnerUserIdAndRequestId(Long owner,String requestId);
    Optional<ImportUpload> findFirstByStatusOrderByIdAsc(ImportUpload.Status status);
    Optional<ImportUpload> findByTaskId(Long taskId);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.status=:next,u.leaseOwner=:token,u.leaseUntil=:until,u.updatedAt=:now,u.version=u.version+1 where u.id=:id and u.status=:expected")
    int claim(@Param("id") Long id,@Param("expected") ImportUpload.Status expected,@Param("next") ImportUpload.Status next,
              @Param("token") String token,@Param("until") LocalDateTime until,@Param("now") LocalDateTime now);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.leaseUntil=:until,u.updatedAt=:now,u.version=u.version+1 where u.id=:id and u.leaseOwner=:token and u.status=:running")
    int heartbeat(@Param("running") ImportUpload.Status running,@Param("id") Long id,@Param("token") String token,@Param("until") LocalDateTime until,@Param("now") LocalDateTime now);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.status=:failed,u.errorMessage=:message,u.failureStage=:stage,u.leaseOwner=null,u.leaseUntil=null,u.updatedAt=:now,u.version=u.version+1 where u.status in :statuses and u.leaseUntil<:now")
    int expire(@Param("failed") ImportUpload.Status failed,@Param("stage") String stage,@Param("statuses") Collection<ImportUpload.Status> statuses,@Param("now") LocalDateTime now,@Param("message") String message);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.taskId=:taskId,u.status=:queued,u.leaseOwner=null,u.leaseUntil=null,u.updatedAt=:now,u.version=u.version+1 where u.id=:id and u.status=:verifying and u.leaseOwner=:token")
    int attachTask(@Param("id") Long id,@Param("token") String token,@Param("taskId") Long taskId,@Param("verifying") ImportUpload.Status verifying,@Param("queued") ImportUpload.Status queued,@Param("now") LocalDateTime now);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.status=:next,u.errorMessage=:message,u.failureStage=:stage,u.leaseOwner=null,u.leaseUntil=null,u.updatedAt=:now,u.version=u.version+1 where u.id=:id and u.leaseOwner=:token and u.status=:expected")
    int finish(@Param("id") Long id,@Param("token") String token,@Param("expected") ImportUpload.Status expected,@Param("next") ImportUpload.Status next,@Param("message") String message,@Param("stage") String stage,@Param("now") LocalDateTime now);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.status=:failed,u.errorMessage=:message,u.failureStage='UPLOAD',u.leaseUntil=null,u.updatedAt=:now,u.version=u.version+1 where u.id=:id and u.ownerUserId=:owner and u.status=:uploading")
    int interrupted(@Param("id") Long id,@Param("owner") Long owner,@Param("uploading") ImportUpload.Status uploading,@Param("failed") ImportUpload.Status failed,@Param("message") String message,@Param("now") LocalDateTime now);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.status=:uploading,u.fileName=:fileName,u.sizeBytes=:sizeBytes,u.taskId=null,u.errorMessage=null,u.failureStage=null,u.leaseOwner=null,u.leaseUntil=:until,u.updatedAt=:now,u.version=u.version+1 where u.id=:id and u.ownerUserId=:owner and u.status in :allowed")
    int resetForUploadRetry(@Param("id") Long id,@Param("owner") Long owner,@Param("allowed") Collection<ImportUpload.Status> allowed,
                            @Param("fileName") String fileName,@Param("sizeBytes") long sizeBytes,@Param("uploading") ImportUpload.Status uploading,
                            @Param("until") LocalDateTime until,@Param("now") LocalDateTime now);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("update ImportUpload u set u.status=:queued,u.errorMessage=null,u.failureStage=null,u.leaseOwner=null,u.leaseUntil=null,u.updatedAt=:now,u.version=u.version+1 where u.id=:id and u.ownerUserId=:owner and u.status in :allowed")
    int resetForQueueRetry(@Param("id") Long id,@Param("owner") Long owner,@Param("allowed") Collection<ImportUpload.Status> allowed,
                           @Param("queued") ImportUpload.Status queued,@Param("now") LocalDateTime now);

    @Modifying(clearAutomatically=true) @Transactional
    @Query("delete from ImportUpload u where u.id=:id and u.ownerUserId=:owner and u.status not in :busy")
    int deleteOwnedIfNotBusy(@Param("id") Long id,@Param("owner") Long owner,@Param("busy") Collection<ImportUpload.Status> busy);

    interface TaskSummary {
        Long getId(); TaskStatus getStatus(); String getErrorMessage(); Long getStoredFileId(); String getReviewReason();
    }
    @Query("select t.id as id,t.status as status,t.errorMessage as errorMessage,t.storedFileId as storedFileId,t.reviewReason as reviewReason from DocumentImportTask t where t.id in :ids")
    List<TaskSummary> taskSummaries(@Param("ids") Collection<Long> ids);
}
