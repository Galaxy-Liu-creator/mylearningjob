package com.example.learning.assistant.service;

import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AssistantReferenceOptionsVO;
import com.example.learning.assistant.retrieve.RetrievalScope;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.util.ChapterOrderComparator;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.subject.repository.SubjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * AI 助教「@」引用资料服务：
 * 1. 返回当前学科下已发布的讲义与题库清单（按章节号自然序排列）；
 * 2. 校验提问请求携带的显式引用均属于当前学科且处于已发布可用状态，禁止静默忽略或跨学科越权引用。
 */
@Service
@RequiredArgsConstructor
public class AssistantReferenceService {

    /** 宽泛总览/梳理/出题意图匹配：命中时在限定范围内优先补充完整有序片段，避免仅靠词面匹配遗漏讲义主体 */
    private static final Pattern BROAD_COVERAGE_PATTERN = Pattern.compile(
            "总结|概括|梳理|重点|大纲|全部|复习|考点|出题|测验|思维导图|笔记|讲了什么|有哪些|核心内容|脉络|框架|对比|比较|目录|概览|整理");

    private final SubjectRepository subjectRepository;
    private final LearningResourceRepository resourceRepository;
    private final LearningResourceBlockRepository blockRepository;
    private final DocumentImportTaskRepository taskRepository;
    private final QuestionRepository questionRepository;

    /** 查询指定学科可供「@」引用的已发布讲义与题库清单。 */
    public AssistantReferenceOptionsVO listOptions(Long subjectId) {
        boolean enabledSubject = subjectRepository.findById(subjectId)
                .filter(s -> Integer.valueOf(1).equals(s.getStatus()))
                .isPresent();
        if (!enabledSubject) {
            throw new BusinessException(ErrorCode.SUBJECT_NOT_FOUND, "学科不存在或已禁用");
        }

        List<AssistantReferenceOptionsVO.ResourceItem> resources = resourceRepository
                .findBySubjectIdAndStatusOrderByCreatedAtDesc(subjectId, ResourceStatus.PUBLISHED)
                .stream()
                .sorted(ChapterOrderComparator.comparing(
                        LearningResource::getTitle,
                        LearningResource::getCreatedAt,
                        LearningResource::getId))
                .map(r -> new AssistantReferenceOptionsVO.ResourceItem(
                        r.getId(),
                        r.getTitle(),
                        blockRepository.countByResourceId(r.getId())))
                .toList();

        List<DocumentImportTask> tasks = taskRepository
                .findBySubjectIdAndImportTypeAndStatusOrderByCreatedAtDesc(
                        subjectId, ImportType.QUESTION_BANK, TaskStatus.PUBLISHED);
        List<QuestionSetCandidate> sets = new ArrayList<>();
        for (DocumentImportTask task : tasks) {
            if (task.getStoredFileId() == null) {
                continue;
            }
            long count = questionRepository.countByStatusAndSourceStoredFileId(1, task.getStoredFileId());
            if (count > 0) {
                sets.add(new QuestionSetCandidate(task.getId(), task.getFileName(), count, task.getCreatedAt()));
            }
        }
        sets.sort(ChapterOrderComparator.comparing(
                QuestionSetCandidate::title,
                QuestionSetCandidate::createdAt,
                QuestionSetCandidate::id));
        List<AssistantReferenceOptionsVO.QuestionSetItem> questionSets = sets.stream()
                .map(s -> new AssistantReferenceOptionsVO.QuestionSetItem(s.id(), s.title(), s.questionCount()))
                .toList();

        return new AssistantReferenceOptionsVO(resources, questionSets);
    }

    /**
     * 校验并解析提问请求中的「@」引用范围。
     * 未传或空列表表示默认引用当前学科全部资料；任一指定项不存在、跨学科或未发布时立即显式报错。
     */
    public ResolvedReferences resolve(Long subjectId, List<AskRequest.ContextRef> references, String question) {
        if (references == null || references.isEmpty()) {
            return ResolvedReferences.all();
        }

        Set<Long> resourceIds = new LinkedHashSet<>();
        Set<Long> questionSetTaskIds = new LinkedHashSet<>();
        List<String> labels = new ArrayList<>();

        for (AskRequest.ContextRef ref : references) {
            if (ref == null || ref.type() == null || ref.id() == null) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "引用资料参数不完整");
            }
            switch (ref.type()) {
                case RESOURCE -> {
                    if (!resourceIds.add(ref.id())) {
                        continue;
                    }
                    LearningResource resource = resourceRepository.findById(ref.id())
                            .filter(r -> subjectId.equals(r.getSubjectId()) && r.getStatus() == ResourceStatus.PUBLISHED)
                            .orElseThrow(() -> new BusinessException(
                                    ErrorCode.PARAM_ERROR, "所引用的讲义不存在、不属于当前学科或尚未发布"));
                    labels.add("讲义《" + resource.getTitle() + "》");
                }
                case QUESTION_SET -> {
                    if (!questionSetTaskIds.add(ref.id())) {
                        continue;
                    }
                    DocumentImportTask task = taskRepository.findById(ref.id())
                            .filter(t -> subjectId.equals(t.getSubjectId())
                                    && t.getImportType() == ImportType.QUESTION_BANK
                                    && t.getStatus() == TaskStatus.PUBLISHED
                                    && t.getStoredFileId() != null)
                            .orElseThrow(() -> new BusinessException(
                                    ErrorCode.PARAM_ERROR, "所引用的题库不存在、不属于当前学科或尚未发布"));
                    long count = questionRepository.countByStatusAndSourceStoredFileId(1, task.getStoredFileId());
                    if (count <= 0) {
                        throw new BusinessException(ErrorCode.PARAM_ERROR, "所引用的题库暂无可用题目");
                    }
                    labels.add("题库《" + task.getFileName() + "》");
                }
            }
        }

        boolean preferBroad = isBroadCoverageQuestion(question);
        RetrievalScope scope = new RetrievalScope(
                List.copyOf(resourceIds),
                List.copyOf(questionSetTaskIds),
                preferBroad);
        return new ResolvedReferences(scope, List.copyOf(labels));
    }

    static boolean isBroadCoverageQuestion(String question) {
        if (question == null || question.isBlank()) {
            return true;
        }
        String compact = question.strip();
        return compact.length() <= 10 || BROAD_COVERAGE_PATTERN.matcher(compact).find();
    }

    public record ResolvedReferences(RetrievalScope scope, List<String> labels) {
        public static ResolvedReferences all() {
            return new ResolvedReferences(RetrievalScope.all(), List.of());
        }

        public boolean isScoped() {
            return scope.isScoped();
        }
    }

    private record QuestionSetCandidate(Long id, String title, long questionCount, java.time.LocalDateTime createdAt) {
    }
}
