package com.example.learning.document.service;

import com.example.learning.ai.dto.QuestionBankExtractionResult;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.resource.service.LearningResourceService;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 发布导入内容服务
 * 将AI抽取的结果发布为正式的题目或学习资源
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PublishImportService {

    private final DocumentImportService importService;
    private final LearningResourceService resourceService;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final CategoryRepository categoryRepository;
    private final SubjectRepository subjectRepository;
    private final ObjectMapper objectMapper;

    /**
     * 发布导入任务
     */
    @Transactional
    void publishTask(Long taskId) {
        publishTaskInternal(taskId, null);
    }

    @Transactional
    public void publishTask(Long taskId, Long reviewerId, boolean reviewerOrAdmin) {
        if (!reviewerOrAdmin) throw new BusinessException(ErrorCode.FORBIDDEN);
        publishTaskInternal(taskId, reviewerId);
    }

    private void publishTaskInternal(Long taskId, Long reviewerId) {
        DocumentImportTask task = importService.getTask(taskId);

        if (task.getStatus() == TaskStatus.ARCHIVED) {
            throw new BusinessException(ErrorCode.IMPORT_TASK_ARCHIVED);
        }
        if (task.getAiResult() == null) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "任务尚未完成AI抽取");
        }
        if (task.getStatus() != TaskStatus.REVIEWING) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅待审核任务可以发布");
        }
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "历史导入任务已冻结，不能发布");
        }

        try {
            if (task.getImportType() == ImportType.QUESTION_BANK) {
                publishQuestions(task);
            } else {
                publishResource(task);
            }

            // 标记任务为已发布
            if (reviewerId == null) importService.markAsPublished(taskId);
            else importService.markAsPublished(taskId, reviewerId);

            log.info("导入任务发布成功, taskId={}, type={}", taskId, task.getImportType());
        } catch (Exception e) {
            log.error("发布导入任务失败, taskId={}", taskId, e);
            throw new BusinessException(ErrorCode.PUBLISH_FAILED, e.getMessage());
        }
    }

    /**
     * 发布题目。
     * <p>分类兜底：task.categoryId 为空时，按「学科名作父分类 + 章节名作子分类」find-or-create；
     * ESSAY 题答案写入 referenceAnswer（answer 列长 255 且语义为客观题答案）；
     * 单题失败（如 AI 输出了未知题型）仅告警跳过，不影响整体发布。
     */
    private void publishQuestions(DocumentImportTask task) throws JsonProcessingException {
        QuestionBankExtractionResult result = objectMapper.readValue(
                task.getAiResult(), QuestionBankExtractionResult.class);

        int questionCount = 0;
        int skippedCount = 0;

        for (QuestionBankExtractionResult.Chapter chapter : result.getChapters()) {
            Long categoryId = resolveCategoryId(task, chapter);

            for (QuestionBankExtractionResult.QuestionDraft draft : chapter.getQuestions()) {
                try {
                    QuestionType type = QuestionType.valueOf(draft.getType());

                    Question question = new Question();
                    question.setCategoryId(categoryId);
                    question.setType(type);
                    question.setContent(draft.getContent());
                    if (type == QuestionType.ESSAY) {
                        // 大题：答案是长文本参考答案，answer 列（255、客观题语义）置空
                        question.setReferenceAnswer(draft.getAnswer());
                        question.setAnswer(null);
                    } else {
                        String answer = draft.getAnswer();
                        if (answer != null && answer.length() > 255) {
                            answer = answer.substring(0, 255);
                        }
                        question.setAnswer(answer);
                    }
                    question.setAnalysis(draft.getAnalysis());
                    question.setDifficulty(draft.getDifficulty() != null ? draft.getDifficulty() : 3);
                    question.setStatus(1);

                    // 保存知识点
                    if (draft.getKnowledgePoints() != null && !draft.getKnowledgePoints().isEmpty()) {
                        question.setKnowledgePoints(objectMapper.writeValueAsString(draft.getKnowledgePoints()));
                    }

                    // 保存来源信息
                    question.setSourceFileUrl("stored-file:" + task.getStoredFileId());
                    question.setSourceStoredFileId(task.getStoredFileId());
                    question.setSourcePage(draft.getPageNo());

                    question = questionRepository.save(question);

                    // 保存选项（仅选择题）
                    if (draft.getOptions() != null && !draft.getOptions().isEmpty()) {
                        for (QuestionBankExtractionResult.Option optionData : draft.getOptions()) {
                            QuestionOption option = new QuestionOption();
                            option.setQuestionId(question.getId());
                            option.setLabel(optionData.getLabel());
                            option.setContent(optionData.getContent());
                            optionRepository.save(option);
                        }
                    }

                    questionCount++;
                } catch (Exception e) {
                    skippedCount++;
                    log.warn("发布单题失败已跳过, taskId={}, type={}, 原因: {}",
                            task.getId(), draft.getType(), e.getMessage());
                }
            }
        }

        log.info("发布题目完成, taskId={}, count={}, skipped={}", task.getId(), questionCount, skippedCount);
    }

    /**
     * 解析题目归属分类：
     * 任务已指定 categoryId 则直接使用；否则按学科名 find-or-create 顶级分类，
     * 再按章节名 find-or-create 其下子分类（章节名为空时挂顶级分类本身）。
     */
    private Long resolveCategoryId(DocumentImportTask task, QuestionBankExtractionResult.Chapter chapter) {
        if (task.getCategoryId() != null) {
            return task.getCategoryId();
        }

        String subjectName = task.getSubjectId() == null ? null
                : subjectRepository.findById(task.getSubjectId()).map(Subject::getName).orElse(null);
        if (subjectName == null || subjectName.isBlank()) {
            subjectName = "未分类";
        }

        Category parent = findOrCreateCategory(subjectName, null);

        String chapterName = chapter.getName();
        if (chapterName == null || chapterName.isBlank()) {
            return parent.getId();
        }
        return findOrCreateCategory(chapterName, parent.getId()).getId();
    }

    private Category findOrCreateCategory(String name, Long parentId) {
        // category.name 列长 50，防止 AI 输出超长章节名导致整体发布失败
        String finalName = name.length() > 50 ? name.substring(0, 50) : name;
        return (parentId == null
                ? categoryRepository.findFirstByNameAndParentIdIsNull(finalName)
                : categoryRepository.findFirstByNameAndParentId(finalName, parentId))
                .orElseGet(() -> {
                    Category category = new Category();
                    category.setName(finalName);
                    category.setParentId(parentId);
                    category.setSort(0);
                    return categoryRepository.save(category);
                });
    }

    /**
     * 发布学习资源
     */
    private void publishResource(DocumentImportTask task) {
        resourceService.publishFromImportTask(task);
    }
}
