package com.example.learning.assistant.retrieve;

import com.example.learning.document.entity.DocumentChunk;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentChunkRepository;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.LearningResourceBlock;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceBlockRepository;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.example.learning.subject.service.SubjectCatalogService;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestDataNames;
import com.example.learning.support.TestPrincipals;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 真实 MySQL 8 ngram 全文检索与学科隔离集成测试。
 * 注意：InnoDB FULLTEXT 索引仅在事务提交后可见，故本类不加类级 @Transactional，
 * 并在 @AfterEach 中显式清理测试数据。
 */
@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-contexts",
        "app.security.password.pwned-check-enabled=false",
        "app.import-upload.worker.enabled=false"
})
class FulltextRetrieverIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired private FulltextRetriever retriever;
    @Autowired private SubjectCatalogService catalog;
    @Autowired private SubjectRepository subjects;
    @Autowired private CategoryRepository categories;
    @Autowired private QuestionRepository questions;
    @Autowired private QuestionOptionRepository options;
    @Autowired private LearningResourceRepository resources;
    @Autowired private LearningResourceBlockRepository blocks;
    @Autowired private DocumentImportTaskRepository tasks;
    @Autowired private DocumentChunkRepository chunks;
    @Autowired private StoredFileRepository files;
    @Autowired private UserRepository users;
    @Autowired private JdbcTemplate jdbc;

    private User admin;
    private final List<Long> createdChunkTaskIds = new ArrayList<>();
    private final List<Long> createdBlockResourceIds = new ArrayList<>();
    private final List<Long> createdQuestionIds = new ArrayList<>();
    private final List<Long> createdTaskIds = new ArrayList<>();
    private final List<Long> createdFileIds = new ArrayList<>();
    private final List<Long> createdCategoryIds = new ArrayList<>();
    private final List<Long> createdSubjectIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        admin = users.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username("ragft"), "ROLE_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        createdChunkTaskIds.forEach(id -> jdbc.update("DELETE FROM document_chunk WHERE task_id = ?", id));
        createdBlockResourceIds.forEach(id -> {
            jdbc.update("DELETE FROM learning_resource_block WHERE resource_id = ?", id);
            jdbc.update("DELETE FROM learning_resource WHERE id = ?", id);
        });
        createdQuestionIds.forEach(id -> {
            jdbc.update("DELETE FROM question_option WHERE question_id = ?", id);
            jdbc.update("DELETE FROM question WHERE id = ?", id);
        });
        createdTaskIds.forEach(id -> jdbc.update("DELETE FROM document_import_task WHERE id = ?", id));
        createdFileIds.forEach(id -> jdbc.update("DELETE FROM stored_file WHERE id = ?", id));
        createdCategoryIds.stream().sorted((a, b) -> Long.compare(b, a))
                .forEach(id -> jdbc.update("DELETE FROM category WHERE id = ?", id));
        createdSubjectIds.forEach(id -> {
            jdbc.update("DELETE FROM category WHERE subject_id = ?", id);
            jdbc.update("DELETE FROM subject_name_claim WHERE subject_id = ?", id);
            jdbc.update("DELETE FROM subject WHERE id = ?", id);
        });
        if (admin != null && admin.getId() != null) {
            jdbc.update("DELETE FROM user WHERE id = ?", admin.getId());
        }
    }

    @Test
    void richBlockAndQuestionOption_areSearchableAndHydrated_withStrictSubjectIsolation() {
        var adminActor = TestPrincipals.user(admin.getId(), admin.getUsername(), "ROLE_ADMIN");
        Subject subjectA = catalog.create(new CreateSubjectRequest("计网测试" + suffix(), null, 1), adminActor);
        Subject subjectB = catalog.create(new CreateSubjectRequest("高数测试" + suffix(), null, 2), adminActor);
        createdSubjectIds.add(subjectA.getId());
        createdSubjectIds.add(subjectB.getId());

        // 1. 仅存在于 content_markdown 与 worked_examples_json 的独特术语
        LearningResource resA = new LearningResource();
        resA.setSubjectId(subjectA.getId());
        resA.setTitle("拥塞控制讲义");
        resA.setStatus(ResourceStatus.PUBLISHED);
        resA = resources.saveAndFlush(resA);
        createdBlockResourceIds.add(resA.getId());

        LearningResourceBlock blockA = new LearningResourceBlock();
        blockA.setResourceId(resA.getId());
        blockA.setTitle("传输控制基础");
        blockA.setSummary("概览");
        blockA.setContentMarkdown("快重传与快恢复机制通过重复确认快速检测丢包。");
        blockA.setWorkedExamplesJson("[{\"title\":\"例题\",\"prompt\":\"收到三个冗余确认如何调整窗口\",\"solution\":\"减半阈值\",\"answer\":\"进入快恢复\"}]");
        blockA.setSort(0);
        blocks.saveAndFlush(blockA);

        // 2. 关键词仅出现在选择题选项中
        Category rootA = catalog.root(subjectA.getId());
        Question qA = new Question();
        qA.setCategoryId(rootA.getId());
        qA.setType(QuestionType.SINGLE);
        qA.setContent("下列哪项属于链路状态路由协议？");
        qA.setAnswer("B");
        qA.setAnalysis("采用迪杰斯特拉最短路径算法");
        qA.setDifficulty(2);
        qA.setStatus(1);
        qA = questions.saveAndFlush(qA);
        createdQuestionIds.add(qA.getId());

        QuestionOption optA = new QuestionOption();
        optA.setQuestionId(qA.getId());
        optA.setLabel("A");
        optA.setContent("距离矢量路由信息协议");
        options.saveAndFlush(optA);

        QuestionOption optB = new QuestionOption();
        optB.setQuestionId(qA.getId());
        optB.setLabel("B");
        optB.setContent("开放最短路径优先协议");
        options.saveAndFlush(optB);

        // 命中富文本正文，且在学科 B 中完全隔离
        List<Snippet> richHitsA = retriever.retrieve(subjectA.getId(), "快重传 冗余确认", 6);
        assertFalse(richHitsA.isEmpty(), "应能命中 content_markdown 中的关键词");
        assertTrue(richHitsA.stream().anyMatch(s -> "BLOCK".equals(s.sourceType()) && s.text().contains("快重传与快恢复")));
        assertTrue(retriever.retrieve(subjectB.getId(), "快重传 冗余确认", 6).isEmpty(), "其他学科不得检索到本学科讲义");

        // 命中仅存在于选项中的关键词，且片段附带【选项】
        List<Snippet> optHitsA = retriever.retrieve(subjectA.getId(), "开放最短路径优先协议", 6);
        assertFalse(optHitsA.isEmpty(), "应能命中仅在 question_option 中的关键词");
        assertTrue(optHitsA.stream().anyMatch(s -> "QUESTION".equals(s.sourceType())
                && s.text().contains("【选项】")
                && s.text().contains("B. 开放最短路径优先协议")));
        assertTrue(retriever.retrieve(subjectB.getId(), "开放最短路径优先协议", 6).isEmpty(), "其他学科不得检索到本学科题目");
    }

    @Test
    void chunkGate_blocksReviewingRejectedAndDeletedResourceChunks_andAllowsPublished() {
        var adminActor = TestPrincipals.user(admin.getId(), admin.getUsername(), "ROLE_ADMIN");
        Subject subject = catalog.create(new CreateSubjectRequest("操作测试" + suffix(), null, 1), adminActor);
        createdSubjectIds.add(subject.getId());

        // 已发布且存在活跃资源
        DocumentImportTask publishedTask = createTaskWithChunk(subject.getId(), TaskStatus.PUBLISHED,
                "已发布文档.pdf", "多级反馈队列调度策略可兼顾响应时间与吞吐量");
        LearningResource liveRes = new LearningResource();
        liveRes.setSubjectId(subject.getId());
        liveRes.setTaskId(publishedTask.getId());
        liveRes.setTitle("调度讲义");
        liveRes.setStatus(ResourceStatus.PUBLISHED);
        liveRes = resources.saveAndFlush(liveRes);
        createdBlockResourceIds.add(liveRes.getId());

        // 未审核（REVIEWING）、已驳回（REJECTED）、以及已发布但资源被删的任务
        createTaskWithChunk(subject.getId(), TaskStatus.REVIEWING, "待审文档.pdf", "未审核私密推导过程禁止泄露");
        createTaskWithChunk(subject.getId(), TaskStatus.REJECTED, "驳回文档.pdf", "被驳回错误公式不得召回");
        createTaskWithChunk(subject.getId(), TaskStatus.PUBLISHED, "已删资源文档.pdf", "已被管理员删除的幽灵讲义内容");

        List<Snippet> liveHits = retriever.retrieve(subject.getId(), "多级反馈队列调度", 6);
        assertTrue(liveHits.stream().anyMatch(s -> "CHUNK".equals(s.sourceType()) && s.text().contains("多级反馈队列")));

        assertTrue(retriever.retrieve(subject.getId(), "未审核私密推导", 6).isEmpty(), "REVIEWING 切片不得被检索");
        assertTrue(retriever.retrieve(subject.getId(), "被驳回错误公式", 6).isEmpty(), "REJECTED 切片不得被检索");
        assertTrue(retriever.retrieve(subject.getId(), "幽灵讲义内容", 6).isEmpty(), "已删学习资源的残留切片不得被检索");
    }

    @Test
    void questionIsolation_preventsDuplicateLegacyCrossBleed_andSurvivesSubjectRename() {
        // 1. 两个同名历史学科 + 未绑定历史分类：不得因同名歧义而跨学科串题
        String dupName = "历史同名" + suffix();
        Subject dup1 = new Subject();
        dup1.setName(dupName); dup1.setSort(0); dup1.setStatus(1);
        dup1 = subjects.saveAndFlush(dup1);
        createdSubjectIds.add(dup1.getId());

        Subject dup2 = new Subject();
        dup2.setName(dupName); dup2.setSort(1); dup2.setStatus(1);
        dup2 = subjects.saveAndFlush(dup2);
        createdSubjectIds.add(dup2.getId());

        Category legacyDupCat = new Category();
        legacyDupCat.setName(dupName); legacyDupCat.setSort(0);
        legacyDupCat = categories.saveAndFlush(legacyDupCat);
        createdCategoryIds.add(legacyDupCat.getId());

        Question qDup = new Question();
        qDup.setCategoryId(legacyDupCat.getId());
        qDup.setType(QuestionType.JUDGE);
        qDup.setContent("历史同名学科歧义验证题目");
        qDup.setAnswer("T");
        qDup.setDifficulty(1);
        qDup.setStatus(1);
        qDup = questions.saveAndFlush(qDup);
        createdQuestionIds.add(qDup.getId());

        assertTrue(retriever.retrieve(dup1.getId(), "历史同名学科歧义验证", 6).isEmpty(),
                "存在同名历史学科歧义时不得按名称盲目串题");
        assertTrue(retriever.retrieve(dup2.getId(), "历史同名学科歧义验证", 6).isEmpty());

        // 2. 唯一历史学科改名后，SubjectCatalogService.rename 会同步改名并绑定 ID，AI 助教仍可检索
        String oldName = "旧计网" + suffix();
        String newName = "新计网" + suffix();
        Subject legacyUnique = new Subject();
        legacyUnique.setName(oldName); legacyUnique.setSort(0); legacyUnique.setStatus(1);
        legacyUnique = subjects.saveAndFlush(legacyUnique);
        createdSubjectIds.add(legacyUnique.getId());

        Category legacyRoot = new Category();
        legacyRoot.setName(oldName); legacyRoot.setSort(0);
        legacyRoot = categories.saveAndFlush(legacyRoot);
        createdCategoryIds.add(legacyRoot.getId());

        Question qLegacy = new Question();
        qLegacy.setCategoryId(legacyRoot.getId());
        qLegacy.setType(QuestionType.JUDGE);
        qLegacy.setContent("滑动窗口协议改名后依然可检索");
        qLegacy.setAnswer("T");
        qLegacy.setDifficulty(2);
        qLegacy.setStatus(1);
        qLegacy = questions.saveAndFlush(qLegacy);
        createdQuestionIds.add(qLegacy.getId());

        var adminActor = TestPrincipals.user(admin.getId(), admin.getUsername(), "ROLE_ADMIN");
        catalog.rename(legacyUnique, newName, adminActor);
        subjects.saveAndFlush(legacyUnique);

        List<Snippet> afterRename = retriever.retrieve(legacyUnique.getId(), "滑动窗口协议", 6);
        assertFalse(afterRename.isEmpty(), "历史学科改名后应仍能通过 ID 绑定的根分类检索到题库");
    }

    @Test
    void scopedRetrieval_isolatesSelectedResourcesAndQuestionSets_andCoversZeroHitOverview() {
        var adminActor = TestPrincipals.user(admin.getId(), admin.getUsername(), "ROLE_ADMIN");
        Subject os = catalog.create(new CreateSubjectRequest("操作系统范围测试" + suffix(), null, 1), adminActor);
        createdSubjectIds.add(os.getId());
        Category root = catalog.root(os.getId());

        // 讲义 A 与 讲义 B 都包含「调度」关键词，但各有独有内容
        LearningResource resA = new LearningResource();
        resA.setSubjectId(os.getId());
        resA.setTitle("第1章 操作系统引论");
        resA.setStatus(ResourceStatus.PUBLISHED);
        resA = resources.saveAndFlush(resA);
        createdBlockResourceIds.add(resA.getId());

        LearningResourceBlock blockA = new LearningResourceBlock();
        blockA.setResourceId(resA.getId());
        blockA.setTitle("用户态与内核态");
        blockA.setSummary("特权指令与调度机制基础");
        blockA.setContentMarkdown("内核态执行特权指令，用户态通过系统调用陷入内核完成调度。");
        blockA.setSort(0);
        blocks.saveAndFlush(blockA);

        LearningResource resB = new LearningResource();
        resB.setSubjectId(os.getId());
        resB.setTitle("第2章 内存管理");
        resB.setStatus(ResourceStatus.PUBLISHED);
        resB = resources.saveAndFlush(resB);
        createdBlockResourceIds.add(resB.getId());

        LearningResourceBlock blockB = new LearningResourceBlock();
        blockB.setResourceId(resB.getId());
        blockB.setTitle("虚拟内存调度");
        blockB.setSummary("页面置换与调度算法");
        blockB.setContentMarkdown("请求分页系统通过缺页中断实现页面置换调度。");
        blockB.setSort(0);
        blocks.saveAndFlush(blockB);

        // 题库 A（已发布套题）
        DocumentImportTask setTask = createPublishedQuestionSetTask(os.getId(), "第1章练习题");
        Question qSetA = new Question();
        qSetA.setCategoryId(root.getId());
        qSetA.setSourceStoredFileId(setTask.getStoredFileId());
        qSetA.setType(QuestionType.SINGLE);
        qSetA.setContent("下列哪种调度算法可能导致饥饿现象？");
        qSetA.setAnswer("A");
        qSetA.setAnalysis("短作业优先调度可能使长作业长期等待");
        qSetA.setDifficulty(2);
        qSetA.setStatus(1);
        qSetA = questions.saveAndFlush(qSetA);
        createdQuestionIds.add(qSetA.getId());

        final Long resAId = resA.getId();
        final Long setTaskId = setTask.getId();

        // 1. 仅 @ 引用讲义 A：绝不能混入讲义 B 或题库 A
        List<Snippet> onlyResA = retriever.retrieve(
                os.getId(), "调度", 10, new RetrievalScope(List.of(resAId), List.of(), false));
        assertFalse(onlyResA.isEmpty());
        assertTrue(onlyResA.stream().allMatch(s -> "BLOCK".equals(s.sourceType()) && resAId.equals(s.resourceId())),
                "仅引用讲义 A 时不得检索到其他讲义或题库");

        // 2. 仅 @ 引用题库 A：绝不能混入讲义 A/B
        List<Snippet> onlySetA = retriever.retrieve(
                os.getId(), "调度", 10, new RetrievalScope(List.of(), List.of(setTaskId), false));
        assertEquals(1, onlySetA.size());
        assertEquals("QUESTION", onlySetA.get(0).sourceType());
        assertEquals(qSetA.getId(), onlySetA.get(0).sourceId());

        // 3. @ 引用讲义 A 但查询词与正文完全无关（如宽泛总结）：仍应按序兜底加载讲义 A 板块
        List<Snippet> zeroHitFallback = retriever.retrieve(
                os.getId(), "毫无匹配度的词组", 10, new RetrievalScope(List.of(resAId), List.of(), true));
        assertFalse(zeroHitFallback.isEmpty(), "显式引用讲义时即使全文零命中也应兜底返回有序讲义内容");
        assertTrue(zeroHitFallback.stream().allMatch(s -> resAId.equals(s.resourceId())));
        assertTrue(zeroHitFallback.get(0).text().contains("第1章 操作系统引论"));
    }

    private DocumentImportTask createPublishedQuestionSetTask(Long subjectId, String fileName) {
        StoredFile sf = new StoredFile();
        sf.setOwnerUserId(admin.getId());
        sf.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        sf.setOriginalName(fileName + ".pdf");
        sf.setStorageKey("ragft-set/" + UUID.randomUUID());
        sf.setDetectedMediaType("application/pdf");
        sf.setSizeBytes(120L);
        sf.setSha256("b".repeat(64));
        sf.setStatus(StoredFile.Status.SAFE);
        sf.setVisibility(StoredFile.Visibility.PRIVATE);
        sf = files.saveAndFlush(sf);
        createdFileIds.add(sf.getId());

        DocumentImportTask t = new DocumentImportTask();
        t.setOwnerUserId(admin.getId());
        t.setStoredFileId(sf.getId());
        t.setFileName(fileName);
        t.setImportType(ImportType.QUESTION_BANK);
        t.setSubjectId(subjectId);
        t.setStatus(TaskStatus.PUBLISHED);
        t = tasks.saveAndFlush(t);
        createdTaskIds.add(t.getId());
        return t;
    }

    private DocumentImportTask createTaskWithChunk(Long subjectId, TaskStatus status, String fileName, String content) {
        StoredFile sf = new StoredFile();
        sf.setOwnerUserId(admin.getId());
        sf.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        sf.setOriginalName(fileName);
        sf.setStorageKey("ragft/" + UUID.randomUUID());
        sf.setDetectedMediaType("application/pdf");
        sf.setSizeBytes(100L);
        sf.setSha256("a".repeat(64));
        sf.setStatus(StoredFile.Status.SAFE);
        sf.setVisibility(StoredFile.Visibility.PRIVATE);
        sf = files.saveAndFlush(sf);
        createdFileIds.add(sf.getId());

        DocumentImportTask t = new DocumentImportTask();
        t.setOwnerUserId(admin.getId());
        t.setStoredFileId(sf.getId());
        t.setFileName(fileName);
        t.setImportType(ImportType.LEARNING_RESOURCE);
        t.setSubjectId(subjectId);
        t.setStatus(status);
        t.setExtractedText(content);
        t = tasks.saveAndFlush(t);
        createdTaskIds.add(t.getId());

        DocumentChunk chunk = new DocumentChunk();
        chunk.setTaskId(t.getId());
        chunk.setChunkIndex(0);
        chunk.setContent(content);
        chunk.setTokenCount(content.length());
        chunks.saveAndFlush(chunk);
        createdChunkTaskIds.add(t.getId());
        return t;
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 6);
    }
}
