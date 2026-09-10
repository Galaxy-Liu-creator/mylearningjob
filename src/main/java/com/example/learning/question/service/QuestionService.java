package com.example.learning.question.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.PageResult;
import com.example.learning.common.util.TextUtils;
import com.example.learning.config.CacheConfig;
import com.example.learning.question.dto.OptionVO;
import com.example.learning.question.dto.QuestionBriefVO;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.question.dto.SubmitRequest;
import com.example.learning.question.dto.SubmitResultVO;
import com.example.learning.question.entity.AnswerRecord;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.event.AnswerGradedEvent;
import com.example.learning.question.repository.AnswerRecordRepository;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.grading.GradingService;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class QuestionService {

    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final CategoryRepository categoryRepository;
    private final AnswerRecordRepository answerRecordRepository;
    private final GradingService gradingService;
    private final FavoriteQuery favoriteQuery;
    private final ApplicationEventPublisher eventPublisher;

    public QuestionService(QuestionRepository questionRepository,
                           QuestionOptionRepository optionRepository,
                           CategoryRepository categoryRepository,
                           AnswerRecordRepository answerRecordRepository,
                           GradingService gradingService,
                           FavoriteQuery favoriteQuery,
                           ApplicationEventPublisher eventPublisher) {
        this.questionRepository = questionRepository;
        this.optionRepository = optionRepository;
        this.categoryRepository = categoryRepository;
        this.answerRecordRepository = answerRecordRepository;
        this.gradingService = gradingService;
        this.favoriteQuery = favoriteQuery;
        this.eventPublisher = eventPublisher;
    }

    /** 3.2 题目列表（brief，不查选项） */
    public PageResult<QuestionBriefVO> list(Long categoryId, QuestionType type, Integer difficulty,
                                            String keyword, String sort, int page, int size) {
        Set<Long> categoryIds = resolveCategoryIds(categoryId);
        boolean hot = "hot".equalsIgnoreCase(sort);

        Specification<Question> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), 1));
            if (categoryIds != null) {
                predicates.add(root.get("categoryId").in(categoryIds));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (difficulty != null) {
                predicates.add(cb.equal(root.get("difficulty"), difficulty));
            }
            if (keyword != null && !keyword.isBlank()) {
                predicates.add(cb.like(root.get("content"), "%" + keyword.trim() + "%"));
            }
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                if (hot) {
                    Subquery<Long> sub = query.subquery(Long.class);
                    Root<AnswerRecord> record = sub.from(AnswerRecord.class);
                    sub.select(cb.count(record)).where(cb.equal(record.get("questionId"), root.get("id")));
                    query.orderBy(cb.desc(sub), cb.desc(root.get("id")));
                } else {
                    query.orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Question> result = questionRepository.findAll(spec, PageRequest.of(Math.max(page - 1, 0), size));
        List<Question> questions = result.getContent();

        List<Long> ids = questions.stream().map(Question::getId).toList();
        Map<Long, Long> answerCounts = answerCounts(ids);
        Map<Long, String> categoryNames = categoryNames(
                questions.stream().map(Question::getCategoryId).collect(Collectors.toSet()));

        List<QuestionBriefVO> records = questions.stream()
                .map(q -> new QuestionBriefVO(q.getId(), q.getCategoryId(),
                        categoryNames.getOrDefault(q.getCategoryId(), ""),
                        q.getType(), TextUtils.brief(q.getContent()), q.getDifficulty(),
                        answerCounts.getOrDefault(q.getId(), 0L), q.getCreatedAt()))
                .toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }

    /** 3.3 题目详情（mode=practice 时 answer/referenceAnswer/analysis 置 null） */
    public QuestionDetailVO detail(Long userId, Long questionId, String mode) {
        Question question = getActiveQuestion(questionId);
        boolean view = "view".equalsIgnoreCase(mode);
        List<OptionVO> options = loadOptions(question);
        boolean favorite = favoriteQuery.isFavorite(userId, questionId);
        String categoryName = categoryNames(Set.of(question.getCategoryId()))
                .getOrDefault(question.getCategoryId(), "");
        return new QuestionDetailVO(question.getId(), question.getCategoryId(), categoryName,
                question.getType(), question.getContent(), options, question.getDifficulty(), favorite,
                view ? question.getAnswer() : null,
                view ? question.getReferenceAnswer() : null,
                view ? question.getAnalysis() : null);
    }

    /** 3.4 提交作答：保存 answer_record → 发事件 → 清理统计缓存 → 返回结果（同一事务） */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#userId")
    public SubmitResultVO submit(Long userId, Long questionId, SubmitRequest request) {
        Question question = getActiveQuestion(questionId);
        Boolean correct = gradingService.grade(question.getType(), question.getAnswer(), request.userAnswer());

        AnswerRecord record = new AnswerRecord();
        record.setUserId(userId);
        record.setQuestionId(questionId);
        record.setUserAnswer(request.userAnswer());
        record.setCorrect(correct);
        record.setTimeSpent(request.timeSpent());
        answerRecordRepository.save(record);

        if (correct != null) {
            eventPublisher.publishEvent(new AnswerGradedEvent(userId, questionId, record.getId(), correct));
        }
        return new SubmitResultVO(record.getId(), correct, question.getAnswer(),
                question.getReferenceAnswer(), question.getAnalysis(), request.userAnswer());
    }

    /** 3.5 大题自评：回写记录并通过事件联动错题本（同一事务）；清理统计缓存 */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_STUDY_STATS, key = "#userId")
    public void selfGrade(Long userId, Long recordId, boolean correct) {
        AnswerRecord record = answerRecordRepository.findById(recordId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "答题记录不存在"));
        if (!record.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权操作他人答题记录");
        }
        Question question = questionRepository.findById(record.getQuestionId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "题目不存在"));
        if (question.getType() != QuestionType.ESSAY) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "仅大题支持自评");
        }
        record.setCorrect(correct);
        answerRecordRepository.save(record);
        eventPublisher.publishEvent(new AnswerGradedEvent(userId, record.getQuestionId(), recordId, correct));
    }

    /** 3.6 随机抽题：count=0 返回全部，否则限制数量并打乱 */
    public List<QuestionDetailVO> random(Long userId, Long categoryId, String typesCsv, int count) {
        return randomByCategories(userId, resolveCategoryIds(categoryId), typesCsv, count);
    }

    /**
     * 随机抽题（分类集合版）：categoryIds=null 表示全库；空集合表示无范围（返回空）。
     */
    public List<QuestionDetailVO> randomByCategories(Long userId, Set<Long> categoryIds, String typesCsv, int count) {
        Collection<QuestionType> types = parseTypes(typesCsv);

        List<Long> ids = categoryIds == null
                ? questionRepository.findIdsByTypes(types)
                : questionRepository.findIdsByTypesAndCategories(types, categoryIds);
        if (ids.isEmpty()) {
            return List.of();
        }

        List<Long> picked;
        if (count == 0) {
            // count=0：返回全部题目，不打乱顺序
            picked = ids;
        } else {
            // count>0：打乱后取指定数量，最多50题
            int limit = Math.min(Math.max(count, 1), 50);
            List<Long> shuffled = new ArrayList<>(ids);
            Collections.shuffle(shuffled);
            picked = shuffled.subList(0, Math.min(limit, shuffled.size()));
        }

        Map<Long, Question> questionMap = questionRepository.findAllById(picked).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, List<OptionVO>> optionMap = optionRepository.findByQuestionIdInOrderByLabelAsc(picked).stream()
                .collect(Collectors.groupingBy(o -> o.getQuestionId(),
                        Collectors.mapping(OptionVO::from, Collectors.toList())));
        Set<Long> favorites = favoriteQuery.favoriteQuestionIds(userId, picked);
        Map<Long, String> categoryNames = categoryNames(questionMap.values().stream()
                .map(Question::getCategoryId).collect(Collectors.toSet()));

        List<QuestionDetailVO> result = new ArrayList<>();
        for (Long id : picked) {
            Question q = questionMap.get(id);
            if (q == null) {
                continue;
            }
            List<OptionVO> options = isChoice(q.getType())
                    ? optionMap.getOrDefault(id, List.of()) : List.of();
            result.add(new QuestionDetailVO(q.getId(), q.getCategoryId(),
                    categoryNames.getOrDefault(q.getCategoryId(), ""),
                    q.getType(), q.getContent(), options, q.getDifficulty(),
                    favorites.contains(id), null, null, null));
        }
        return result;
    }

    /**
     * 套题随机练习：只在指定来源套题中抽题。多选题型时先为每一种已选题型保留一个随机名额，
     * 再从余量中随机补齐，确保每个显式选择的题型都参与且最终题量精确等于 count。
     */
    public List<QuestionDetailVO> randomBySourceStoredFileId(Long userId, Long sourceStoredFileId,
                                                            String typesCsv, int count) {
        if (sourceStoredFileId == null) {
            return List.of();
        }
        if (count < 1 || count > 50) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "随机练习题量须在 1 到 50 之间");
        }

        boolean explicitTypes = typesCsv != null && !typesCsv.isBlank();
        Collection<QuestionType> requestedTypes = parseTypes(typesCsv);
        List<Question> eligible = questionRepository
                .findByStatusAndSourceStoredFileIdOrderByIdAsc(1, sourceStoredFileId).stream()
                .filter(question -> requestedTypes.contains(question.getType()))
                .toList();
        if (eligible.isEmpty()) {
            return List.of();
        }

        Map<QuestionType, List<Question>> pools = new HashMap<>();
        for (Question question : eligible) {
            pools.computeIfAbsent(question.getType(), ignored -> new ArrayList<>()).add(question);
        }
        List<QuestionType> includedTypes = requestedTypes.stream()
                .filter(type -> !pools.getOrDefault(type, List.of()).isEmpty())
                .collect(Collectors.toCollection(ArrayList::new));
        if (explicitTypes && includedTypes.size() != requestedTypes.size()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "所选题型在当前套题中没有可练习题目");
        }
        if (count < includedTypes.size()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "题量不能小于所选题型数量");
        }
        if (eligible.size() < count) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "所选题型在当前套题中仅有 " + eligible.size() + " 题，无法组成 " + count + " 题练习");
        }

        List<Question> picked = new ArrayList<>();
        List<Question> remaining = new ArrayList<>();
        for (QuestionType type : includedTypes) {
            List<Question> pool = new ArrayList<>(pools.get(type));
            Collections.shuffle(pool);
            picked.add(pool.remove(0));
            remaining.addAll(pool);
        }
        Collections.shuffle(remaining);
        picked.addAll(remaining.subList(0, count - picked.size()));
        Collections.shuffle(picked);
        return buildDetails(userId, picked, false);
    }

    // ===== helpers =====

    /**
     * 学科题库：按分类集合（学科顶级分类 + 其子分类）返回全部启用题目的详情（view 模式，含答案/解析）。
     * 用于「学科中心 → 题库」一次性展示全部题目 + 解析。
     */
    public List<QuestionDetailVO> detailsByCategories(Long userId, Set<Long> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return List.of();
        }
        List<Question> questions = questionRepository.findByStatusAndCategoryIdInOrderByIdAsc(1, categoryIds);
        return buildDetails(userId, questions, true);
    }

    /**
     * 套题题目：按稳定存储文件 ID 返回该套题全部启用题目。
     * @param includeAnswers true=view(含答案/解析)；false=practice(不含)
     */
    public List<QuestionDetailVO> detailsBySourceStoredFileId(Long userId, Long sourceStoredFileId,
                                                             boolean includeAnswers) {
        if (sourceStoredFileId == null) {
            return List.of();
        }
        List<Question> questions = questionRepository
                .findByStatusAndSourceStoredFileIdOrderByIdAsc(1, sourceStoredFileId);
        return buildDetails(userId, questions, includeAnswers);
    }

    /** 把题目列表组装为 QuestionDetailVO（批量查选项/收藏/分类名，避免 N+1） */
    private List<QuestionDetailVO> buildDetails(Long userId, List<Question> questions, boolean includeAnswers) {
        if (questions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = questions.stream().map(Question::getId).toList();
        Map<Long, List<OptionVO>> optionMap = optionRepository.findByQuestionIdInOrderByLabelAsc(ids).stream()
                .collect(Collectors.groupingBy(o -> o.getQuestionId(),
                        Collectors.mapping(OptionVO::from, Collectors.toList())));
        Set<Long> favorites = favoriteQuery.favoriteQuestionIds(userId, ids);
        Map<Long, String> categoryNames = categoryNames(
                questions.stream().map(Question::getCategoryId).collect(Collectors.toSet()));

        List<QuestionDetailVO> result = new ArrayList<>();
        for (Question q : questions) {
            List<OptionVO> options = isChoice(q.getType())
                    ? optionMap.getOrDefault(q.getId(), List.of()) : List.of();
            result.add(new QuestionDetailVO(q.getId(), q.getCategoryId(),
                    categoryNames.getOrDefault(q.getCategoryId(), ""),
                    q.getType(), q.getContent(), options, q.getDifficulty(),
                    favorites.contains(q.getId()),
                    includeAnswers ? q.getAnswer() : null,
                    includeAnswers ? q.getReferenceAnswer() : null,
                    includeAnswers ? q.getAnalysis() : null));
        }
        return result;
    }

    private Question getActiveQuestion(Long questionId) {
        return questionRepository.findById(questionId)
                .filter(q -> q.getStatus() != null && q.getStatus() == 1)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "题目不存在"));
    }

    private List<OptionVO> loadOptions(Question question) {
        if (!isChoice(question.getType())) {
            return List.of();
        }
        return optionRepository.findByQuestionIdOrderByLabelAsc(question.getId()).stream()
                .map(OptionVO::from)
                .toList();
    }

    private boolean isChoice(QuestionType type) {
        return type == QuestionType.SINGLE || type == QuestionType.MULTIPLE;
    }

    /** categoryId 为 null → 不过滤；否则返回自身 + 子分类 id 集合 */
    private Set<Long> resolveCategoryIds(Long categoryId) {
        if (categoryId == null) {
            return null;
        }
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(categoryId);
        for (Category child : categoryRepository.findByParentId(categoryId)) {
            ids.add(child.getId());
        }
        return ids;
    }

    private Collection<QuestionType> parseTypes(String typesCsv) {
        if (typesCsv == null || typesCsv.isBlank()) {
            return EnumSet.allOf(QuestionType.class);
        }
        Set<QuestionType> types = EnumSet.noneOf(QuestionType.class);
        for (String token : typesCsv.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                types.add(QuestionType.valueOf(trimmed.toUpperCase()));
            } catch (IllegalArgumentException e) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "非法题型: " + trimmed);
            }
        }
        return types.isEmpty() ? EnumSet.allOf(QuestionType.class) : types;
    }

    private Map<Long, Long> answerCounts(Collection<Long> questionIds) {
        if (questionIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : answerRecordRepository.countGroupByQuestionIds(new HashSet<>(questionIds))) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    private Map<Long, String> categoryNames(Set<Long> categoryIds) {
        if (categoryIds.isEmpty()) {
            return Map.of();
        }
        return categoryRepository.findAllById(categoryIds).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
    }
}
