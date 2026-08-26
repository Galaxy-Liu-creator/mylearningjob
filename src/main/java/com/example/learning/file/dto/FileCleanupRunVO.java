package com.example.learning.file.dto;

import com.example.learning.file.entity.FileCleanupRun;

import java.time.LocalDateTime;

/** 管理员可见的清理运行汇总，不包含文件名或存储路径。 */
public record FileCleanupRunVO(
        Long id,
        boolean dryRun,
        FileCleanupRun.RunStatus runStatus,
        int candidateCount,
        int protectedCount,
        int deletedCount,
        int failedCount,
        long candidateBytes,
        long protectedBytes,
        long reclaimedBytes,
        LocalDateTime startedAt,
        LocalDateTime finishedAt) {
}
