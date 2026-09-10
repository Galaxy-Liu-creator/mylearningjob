package com.example.learning.admin.service;

import cn.idev.excel.FastExcel;
import com.example.learning.admin.dto.AdminQuestionVO;
import com.example.learning.admin.dto.ImportResultVO;
import com.example.learning.admin.dto.QuestionExcelRow;
import com.example.learning.admin.dto.QuestionUpsertDTO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.common.result.PageResult;
import com.example.learning.config.CacheConfig;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.question.dto.OptionVO;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.subject.repository.SubjectRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AdminQuestionService {

    private static final List<String> OPTION_LABELS = List.of("A", "B", "C", "D", "E", "F");

    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final CategoryRepository categoryRepository;
    private final DocumentImportTaskRepository taskRepository;
    private final SubjectRepository subjectRepository;

    public AdminQuestionService(QuestionRepository questionRepository,
                                QuestionOptionRepository optionRepository,
                                CategoryRepository categoryRepository,
                                DocumentImportTaskRepository taskRepository,
                                SubjectRepository subjectRepository) {
        this.questionRepository = questionRepository;
        this.optionRepository = optionRepository;
        this.categoryRepository = categoryRepository;
        this.taskRepository = taskRepository;
        this.subjectRepository = subjectRepository;
    }

    /** 5.1.1 题目列表（管理端，含答案与选项） */
    public PageResult<AdminQuestionVO> list(Long categoryId, QuestionType type, String keyword,
                                            Integer status, int page, int size) {
        Set<Long> categoryIds = resolveCategoryIds(categoryId);
        Specification<Question> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (categoryIds != null) {
                predicates.add(root.get("categoryId").in(categoryIds));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (keyword != null && !keyword.isBlank()) {
                predicates.add(cb.like(root.get("content"), "%" + keyword.trim() + "%"));
            }
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                query.orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Question> result = questionRepository.findAll(spec, PageRequest.of(Math.max(page - 1, 0), size));

        List<Long> ids = result.getContent().stream().map(Question::getId).toList();
        Map<Long, List<OptionVO>> optionMap = optionsByQuestion(ids);
        Map<Long, String> categoryNames = categoryNames(result.getContent());

        List<AdminQuestionVO> records = result.getContent().stream()
                .map(q -> toVO(q, optionMap.getOrDefault(q.getId(), List.of()),
                        categoryNames.getOrDefault(q.getCategoryId(), "")))
                .toList();
        return PageResult.of(records, result.getTotalElements(), page, size);
    }

    /** 5.1.2 题目详情（管理端） */
    public AdminQuestionVO get(Long id) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "题目不存在"));
        List<OptionVO> options = optionsByQuestion(List.of(id)).getOrDefault(id, List.of());
        String categoryName = categoryNames(List.of(question)).getOrDefault(question.getCategoryId(), "");
        return toVO(question, options, categoryName);
    }

    /** 5.1.3 新增题目 */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public Long create(QuestionUpsertDTO dto) {
        validateUpsert(dto);
        Question question = new Question();
        applyUpsert(question, dto);
        if (dto.setId() != null) {
            applySetAssignment(question, dto.setId());
        }
        questionRepository.save(question);
        saveOptions(question, dto);
        return question.getId();
    }

    /** 5.1.4 修改题目（选项级联替换） */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void update(Long id, QuestionUpsertDTO dto) {
        validateUpsert(dto);
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "题目不存在"));
        applyUpsert(question, dto);
        if (dto.setId() != null) {
            applySetAssignment(question, dto.setId());
        }
        questionRepository.save(question);
        optionRepository.deleteByQuestionId(id);
        saveOptions(question, dto);
    }

    /** 5.1.5 删除题目（软删 status=0，有答题记录也安全） */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public void delete(Long id) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "题目不存在"));
        question.setStatus(0);
        questionRepository.save(question);
    }

    /** 5.1.6 Excel 导入：逐行校验，分类不存在自动创建到默认科目下 */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.CACHE_CATEGORIES, allEntries = true)
    public ImportResultVO importExcel(MultipartFile file, Long setId) {
        List<QuestionExcelRow> rows;
        try {
            rows = FastExcel.read(file.getInputStream())
                    .head(QuestionExcelRow.class)
                    .sheet()
                    .doReadSync();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "Excel 文件读取失败");
        }
        // 选了套题：预校验任务，整批归入该套题
        DocumentImportTask set = setId == null ? null : requireAssignableSet(setId);

        int successCount = 0;
        List<ImportResultVO.RowError> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            int rowNumber = i + 2; // 第1行为表头
            try {
                importRow(rows.get(i), set);
                successCount++;
            } catch (BusinessException e) {
                errors.add(new ImportResultVO.RowError(rowNumber, e.getMessage()));
            } catch (Exception e) {
                errors.add(new ImportResultVO.RowError(rowNumber, "导入失败: " + e.getMessage()));
            }
        }
        return new ImportResultVO(successCount, errors.size(), errors);
    }

    /** 5.1.7 Excel 导出（categoryId 过滤，attachment 响应） */
    public void exportExcel(Long categoryId, HttpServletResponse response) {
        Set<Long> categoryIds = resolveCategoryIds(categoryId);
        List<Question> questions = categoryIds == null
                ? questionRepository.findAll()
                : questionRepository.findAll((root, query, cb) -> root.get("categoryId").in(categoryIds));

        Map<Long, List<OptionVO>> optionMap = optionsByQuestion(
                questions.stream().map(Question::getId).toList());
        Map<Long, String> categoryNames = categoryNames(questions);

        List<QuestionExcelRow> rows = questions.stream()
                .map(q -> toExcelRow(q, optionMap.getOrDefault(q.getId(), List.of()),
                        categoryNames.getOrDefault(q.getCategoryId(), "")))
                .toList();
        try {
            String filename = URLEncoder.encode("题库导出.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + filename);
            FastExcel.write(response.getOutputStream(), QuestionExcelRow.class)
                    .sheet("题目")
                    .doWrite(rows);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "Excel 导出失败");
        }
    }

    // ===== 内部方法 =====

    private void importRow(QuestionExcelRow row, DocumentImportTask set) {
        QuestionType type = QuestionType.fromLabel(row.getType());
        if (type == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "题型无效（须为 单选/多选/判断/大题）");
        }
        if (row.getContent() == null || row.getContent().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "题干不能为空");
        }
        if (row.getCategory() == null || row.getCategory().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "分类不能为空");
        }
        int difficulty = row.getDifficulty() == null ? 3 : row.getDifficulty();
        if (difficulty < 1 || difficulty > 5) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "难度须为1-5");
        }

        List<OptionVO> options = new ArrayList<>();
        String[] cells = {row.getOptionA(), row.getOptionB(), row.getOptionC(),
                row.getOptionD(), row.getOptionE(), row.getOptionF()};
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != null && !cells[i].isBlank()) {
                options.add(new OptionVO(OPTION_LABELS.get(i), cells[i].trim()));
            }
        }

        QuestionUpsertDTO dto = new QuestionUpsertDTO(
                resolveOrCreateCategory(row.getCategory().trim()),
                type,
                row.getContent().trim(),
                options,
                row.getAnswer() == null ? null : row.getAnswer().trim(),
                row.getReferenceAnswer(),
                row.getAnalysis(),
                difficulty,
                1,
                set == null ? null : set.getId());
        validateUpsert(dto);
        Question question = new Question();
        applyUpsert(question, dto);
        if (set != null) {
            applySetAssignment(question, set.getId());
        }
        questionRepository.save(question);
        saveOptions(question, dto);
    }

    /** 分类按名称查找（章节优先）；不存在则在「默认科目」下自动创建 */
    private Long resolveOrCreateCategory(String name) {
        Category found = categoryRepository.findFirstByName(name).orElse(null);
        if (found != null) {
            return found.getId();
        }
        Category defaultSubject = categoryRepository.findFirstByNameAndParentIdIsNull("默认科目")
                .orElseGet(() -> {
                    Category subject = new Category();
                    subject.setName("默认科目");
                    subject.setParentId(null);
                    subject.setSort(99);
                    return categoryRepository.save(subject);
                });
        Category chapter = new Category();
        chapter.setName(name);
        chapter.setParentId(defaultSubject.getId());
        chapter.setSort(0);
        return categoryRepository.save(chapter).getId();
    }

    private void validateUpsert(QuestionUpsertDTO dto) {
        categoryRepository.findById(dto.categoryId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "分类不存在"));
        boolean choice = dto.type() == QuestionType.SINGLE || dto.type() == QuestionType.MULTIPLE;
        if (choice) {
            List<OptionVO> options = dto.options();
            if (options == null || options.size() < 2 || options.size() > 6) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "选择题须有2-6个选项");
            }
            Set<String> labels = options.stream().map(OptionVO::label).collect(Collectors.toSet());
            if (dto.answer() == null || dto.answer().isBlank()) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "客观题答案必填");
            }
            Set<String> answerLabels = new LinkedHashSet<>(List.of(dto.answer().split(",")));
            for (String label : answerLabels) {
                if (!labels.contains(label.trim())) {
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "答案与选项不匹配: " + label);
                }
            }
            if (dto.type() == QuestionType.SINGLE && answerLabels.size() != 1) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "单选题答案须为单个选项");
            }
        } else if (dto.type() == QuestionType.JUDGE) {
            if (dto.answer() == null || !(dto.answer().trim().equalsIgnoreCase("T")
                    || dto.answer().trim().equalsIgnoreCase("F"))) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "判断题答案须为 T 或 F");
            }
        }
    }

    private void applyUpsert(Question question, QuestionUpsertDTO dto) {
        question.setCategoryId(dto.categoryId());
        question.setType(dto.type());
        question.setContent(dto.content());
        boolean essay = dto.type() == QuestionType.ESSAY;
        question.setAnswer(essay ? null
                : dto.type() == QuestionType.JUDGE ? dto.answer().trim().toUpperCase()
                : normalizeChoiceAnswer(dto.answer()));
        question.setReferenceAnswer(dto.referenceAnswer());
        question.setAnalysis(dto.analysis());
        question.setDifficulty(dto.difficulty());
        question.setStatus(dto.status());
    }

    private DocumentImportTask requireAssignableSet(Long setId) {
        DocumentImportTask task = taskRepository.findById(setId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "套题不存在"));
        if (task.getStatus() == TaskStatus.ARCHIVED) {
            throw new BusinessException(ErrorCode.IMPORT_TASK_ARCHIVED);
        }
        if (task.getImportType() != ImportType.QUESTION_BANK || task.getStatus() != TaskStatus.PUBLISHED) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "套题未发布，无法加入");
        }
        if (task.getStoredFileId() == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "套题来源无效，无法加入");
        }
        return task;
    }

    /** 把题目归入指定套题：写入稳定 storedFileId，并保留题目侧审计字符串。 */
    private void applySetAssignment(Question question, Long setId) {
        DocumentImportTask task = requireAssignableSet(setId);
        question.setSourceFileUrl("stored-file:" + task.getStoredFileId());
        question.setSourceStoredFileId(task.getStoredFileId());
        if (task.getSubjectId() != null) {
            subjectRepository.findById(task.getSubjectId()).ifPresent(subject ->
                    categoryRepository.findFirstByNameAndParentIdIsNull(subject.getName())
                            .ifPresent(root -> question.setCategoryId(root.getId())));
        }
    }

    /** 多选答案升序字母逗号连接（"C,A" → "A,C"） */
    private String normalizeChoiceAnswer(String answer) {
        return List.of(answer.split(",")).stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toUpperCase)
                .distinct()
                .sorted()
                .collect(Collectors.joining(","));
    }

    private void saveOptions(Question question, QuestionUpsertDTO dto) {
        boolean choice = dto.type() == QuestionType.SINGLE || dto.type() == QuestionType.MULTIPLE;
        if (!choice || dto.options() == null) {
            return;
        }
        List<QuestionOption> options = dto.options().stream().map(o -> {
            QuestionOption option = new QuestionOption();
            option.setQuestionId(question.getId());
            option.setLabel(o.label());
            option.setContent(o.content());
            return option;
        }).toList();
        optionRepository.saveAll(options);
    }

    private AdminQuestionVO toVO(Question q, List<OptionVO> options, String categoryName) {
        return new AdminQuestionVO(q.getId(), q.getCategoryId(), categoryName, q.getType(),
                q.getContent(), options, q.getDifficulty(), q.getAnswer(),
                q.getReferenceAnswer(), q.getAnalysis(), q.getStatus(),
                q.getCreatedAt(), q.getUpdatedAt());
    }

    private QuestionExcelRow toExcelRow(Question q, List<OptionVO> options, String categoryName) {
        QuestionExcelRow row = new QuestionExcelRow();
        row.setCategory(SpreadsheetFormulaSanitizer.sanitize(categoryName));
        row.setType(SpreadsheetFormulaSanitizer.sanitize(q.getType().getLabel()));
        row.setContent(SpreadsheetFormulaSanitizer.sanitize(q.getContent()));
        for (OptionVO option : options) {
            switch (option.label()) {
                case "A" -> row.setOptionA(SpreadsheetFormulaSanitizer.sanitize(option.content()));
                case "B" -> row.setOptionB(SpreadsheetFormulaSanitizer.sanitize(option.content()));
                case "C" -> row.setOptionC(SpreadsheetFormulaSanitizer.sanitize(option.content()));
                case "D" -> row.setOptionD(SpreadsheetFormulaSanitizer.sanitize(option.content()));
                case "E" -> row.setOptionE(SpreadsheetFormulaSanitizer.sanitize(option.content()));
                case "F" -> row.setOptionF(SpreadsheetFormulaSanitizer.sanitize(option.content()));
                default -> { }
            }
        }
        row.setAnswer(SpreadsheetFormulaSanitizer.sanitize(q.getAnswer()));
        row.setReferenceAnswer(SpreadsheetFormulaSanitizer.sanitize(q.getReferenceAnswer()));
        row.setAnalysis(SpreadsheetFormulaSanitizer.sanitize(q.getAnalysis()));
        row.setDifficulty(q.getDifficulty());
        return row;
    }

    private Map<Long, List<OptionVO>> optionsByQuestion(List<Long> questionIds) {
        if (questionIds.isEmpty()) {
            return Map.of();
        }
        return optionRepository.findByQuestionIdInOrderByLabelAsc(questionIds).stream()
                .collect(Collectors.groupingBy(QuestionOption::getQuestionId,
                        Collectors.mapping(OptionVO::from, Collectors.toList())));
    }

    private Map<Long, String> categoryNames(List<Question> questions) {
        Set<Long> ids = questions.stream().map(Question::getCategoryId).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return categoryRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
    }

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
}
