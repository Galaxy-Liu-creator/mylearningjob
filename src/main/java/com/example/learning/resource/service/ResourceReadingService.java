package com.example.learning.resource.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.config.CacheConfig;
import com.example.learning.resource.dto.RecordResourceReadRequest;
import com.example.learning.resource.dto.ResourceVO;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.example.learning.study.mapper.ResourceReadingMapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * 讲义阅读进度与续读书签服务：
 * - 校验用户已登录且目标讲义为已发布状态；
 * - 通过数据库唯一键 (user_id, resource_id, study_date) 幂等聚合当日阅读记录；
 * - 支持记录精确离开位置（current_block_sort / scroll_ratio / completed），并在等待用户确认续读前保护既有书签不被覆盖；
 * - 写入后立即失效个人学习统计缓存。
 */
@Service
public class ResourceReadingService {

    private static final int MAX_DELTA_SECONDS = 300;

    private final LearningResourceRepository resourceRepository;
    private final LearningResourceBlockRepository blockRepository;
    private final ResourceReadingMapper resourceReadingMapper;

    public ResourceReadingService(LearningResourceRepository resourceRepository,
                                  LearningResourceBlockRepository blockRepository,
                                  ResourceReadingMapper resourceReadingMapper) {
        this.resourceRepository = resourceRepository;
        this.blockRepository = blockRepository;
        this.resourceReadingMapper = resourceReadingMapper;
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#actor.id()", condition = "#actor != null")
    public void recordReading(Long resourceId, RecordResourceReadRequest request, AuthUser actor) {
        if (actor == null || actor.id() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        LearningResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (resource.getStatus() != ResourceStatus.PUBLISHED) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        int deltaSeconds = request != null && request.deltaSeconds() != null ? request.deltaSeconds() : 0;
        if (deltaSeconds < 0 || deltaSeconds > MAX_DELTA_SECONDS) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "单次阅读时长必须在 0 到 300 秒之间");
        }
        int requestedBlock = request != null && request.lastBlockSort() != null ? request.lastBlockSort() : 0;
        if (requestedBlock < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "板块序号不能为负数");
        }
        double requestedRatio = request != null && request.scrollRatio() != null ? request.scrollRatio() : 0.0;
        if (requestedRatio < 0.0 || requestedRatio > 1.0 || Double.isNaN(requestedRatio)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "滚动进度必须在 0 到 1 之间");
        }

        int totalBlocks = (int) Math.min(Integer.MAX_VALUE, blockRepository.countByResourceId(resourceId));
        int clampedBlock = totalBlocks > 0 ? Math.min(requestedBlock, totalBlocks) : 0;
        int viewIncrement = request != null && Boolean.TRUE.equals(request.opened()) ? 1 : 0;
        boolean preserveBookmark = request != null && Boolean.TRUE.equals(request.preserveBookmark());

        int currentBlockSort = clampedBlock;
        double scrollRatio = Math.round(requestedRatio * 10000.0) / 10000.0;
        boolean completed = request != null && Boolean.TRUE.equals(request.completed());

        // 若正等待用户确认是否从上次位置继续，跨日新建当日行时承接上次书签位置，防止刷新丢失书签
        if (preserveBookmark) {
            ResourceVO.ReadingBookmarkVO prev = resourceReadingMapper.selectLatestBookmark(actor.id(), resourceId);
            if (prev != null) {
                currentBlockSort = totalBlocks > 0 ? Math.min(prev.blockSort(), totalBlocks) : prev.blockSort();
                scrollRatio = Math.max(0.0, Math.min(1.0, prev.scrollRatio()));
                completed = prev.completed();
            }
        }

        resourceReadingMapper.upsertDailyRead(
                actor.id(),
                resource.getId(),
                resource.getSubjectId(),
                LocalDate.now(),
                deltaSeconds,
                clampedBlock,
                currentBlockSort,
                scrollRatio,
                completed,
                preserveBookmark,
                totalBlocks,
                viewIncrement
        );
    }
}
