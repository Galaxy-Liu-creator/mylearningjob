package com.example.learning.questionset.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.util.ChapterOrderComparator;
import com.example.learning.config.CacheConfig;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.QuestionService;
import com.example.learning.questionset.dto.AdminQuestionSetVO;
import com.example.learning.questionset.dto.QuestionSetVO;
import com.example.learning.questionset.dto.QuestionTypeCountVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class QuestionSetService {

    private final DocumentImportTaskRepository taskRepository;
    private final QuestionRepository questionRepository;
    private final QuestionService questionService;
    private final SubjectRepository subjectRepository;
    private final DocumentChunkRepository chunkRepository;

    /** 兼容历史 4 参构造（既有单元测试）。 */
    public QuestionSetService(DocumentImportTaskRepository taskRepository,
                              QuestionRepository questionRepository,
                              QuestionService questionService,
                              SubjectRepository subjectRepository) {
        this(taskRepository, questionRepository, questionService, subjectRepository, null);
    }

    @Autowired
    public QuestionSetService(DocumentImportTaskRepository taskRepository,
                              QuestionRepository questionRepository,
                              QuestionService questionService,
                              SubjectRepository subjectRepository,
                              DocumentChunkRepository chunkRepository) {
        this.taskRepository = taskRepository;
        this.questionRepository = questionRepository;
        this.questionService = questionService;
        this.subjectRepository = subjectRepository;
        this.chunkRepository = chunkRepository;
    }

    /** 学科下的套题列表（过滤 0 题套题，供学习者展示） */
    public List<QuestionSetVO> listBySubject(Long subjectId) {
        List<DocumentImportTask> tasks = taskRepository
                .findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                        subjectId, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED);
        List<QuestionSetVO> sets = new ArrayList<>();
        for (DocumentImportTask t : tasks) {
            long count = questionRepository.countByStatusAndSourceStoredFileId(1, t.getStoredFileId());
            if (count > 0) {
                sets.add(new QuestionSetVO(t.getId(), t.getFileName(), count, t.getCreatedAt()));
            }
        }
        sets.sort(ChapterOrderComparator.comparing(
                QuestionSetVO::name,
                QuestionSetVO::createdAt,
                QuestionSetVO::taskId));
        return sets;
    }

    /** 套题题目（mode=practice|view） */
    public List<QuestionDetailVO> setQuestions(Long taskId, String mode, Long userId) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        boolean includeAnswers = "view".equalsIgnoreCase(mode);
        return questionService.detailsBySourceStoredFileId(userId, task.getStoredFileId(), includeAnswers);
    }

    /** 随机练习配置所需的题型可用量；始终返回四种题型，前端可据此禁用空题型。 */
    public List<QuestionTypeCountVO> questionTypeCounts(Long taskId) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        Map<QuestionType, Long> counts = new EnumMap<>(QuestionType.class);
        for (Object[] row : questionRepository.countGroupByTypeAndStatusAndSourceStoredFileId(1, task.getStoredFileId())) {
            counts.put((QuestionType) row[0], ((Number) row[1]).longValue());
        }
        return Arrays.stream(QuestionType.values())
                .map(type -> new QuestionTypeCountVO(type, counts.getOrDefault(type, 0L)))
                .toList();
    }

    /** 从已发布套题内按题量及题型随机抽取，不暴露答案。 */
    public List<QuestionDetailVO> randomSetQuestions(Long taskId, String types, int count, Long userId) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        return questionService.randomBySourceStoredFileId(userId, task.getStoredFileId(), types, count);
    }

    /** admin 套题选择器：全部已发布题库套题（含 0 题），带学科名 */
    public List<AdminQuestionSetVO> listForAdmin() {
        List<DocumentImportTask> tasks = taskRepository
                .findByImportTypeAndStatusOrderByCreatedAtDesc(ImportType.QUESTION_BANK, TaskStatus.PUBLISHED);
        Map<Long, String> subjectNames = subjectRepository.findAllById(
                        tasks.stream().map(DocumentImportTask::getSubjectId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(Subject::getId, Subject::getName));
        List<AdminQuestionSetVO> result = new ArrayList<>();
        for (DocumentImportTask t : tasks) {
            long count = questionRepository.countByStatusAndSourceStoredFileId(1, t.getStoredFileId());
            result.add(new AdminQuestionSetVO(t.getId(), t.getFileName(), t.getSubjectId(),
                    t.getSubjectId() == null ? "" : subjectNames.getOrDefault(t.getSubjectId(), ""), count));
        }
        return result;
    }

    /** admin：重命名套题（展示名=任务 fileName；题目继续通过 stored_file_id 稳定关联） */
    @Transactional
    public void renameSet(Long taskId, String name) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "套题名称不能为空");
        }
        task.setFileName(name.trim());
        taskRepository.save(task);
    }

    /**
     * admin：删除套题。deleteQuestions=false 仅解除关联（题目保留在分类题库）；
     * true 连题目一起软删。任务行删除后套题从各列表消失。
     */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void deleteSet(Long taskId, boolean deleteQuestions) {
        DocumentImportTask task = requirePublishedQuestionBank(taskId);
        if (deleteQuestions) {
            questionRepository.softDeleteBySourceStoredFileId(task.getStoredFileId());
        } else {
            questionRepository.clearSourceStoredFile(task.getStoredFileId());
        }
        if (chunkRepository != null) {
            chunkRepository.deleteByTaskId(taskId);
        }
        taskRepository.delete(task);
    }

    /** 校验任务存在且为已发布题库套题，返回任务 */
    public DocumentImportTask requirePublishedQuestionBank(Long taskId) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "套题不存在"));
        if (task.getStatus() == TaskStatus.ARCHIVED) {
            throw new BusinessException(ErrorCode.IMPORT_TASK_ARCHIVED);
        }
        if (task.getImportType() != ImportType.QUESTION_BANK || task.getStatus() != TaskStatus.PUBLISHED) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "套题不存在或未发布");
        }
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "套题不存在或来源无效");
        }
        return task;
    }
}
