package com.example.learning.subject.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.dto.*;
import com.example.learning.document.entity.*;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.document.service.*;
import com.example.learning.document.upload.*;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.question.repository.*;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.entity.*;
import com.example.learning.subject.repository.*;
import com.example.learning.support.*;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-contexts","app.security.password.pwned-check-enabled=false","app.import-upload.worker.enabled=false"})
@AutoConfigureMockMvc
class SubjectImportReviewIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired SubjectCatalogService catalog;
    @Autowired SubjectRepository subjects;
    @Autowired SubjectApplicationRepository applications;
    @Autowired CategoryRepository categories;
    @Autowired UserRepository users;
    @Autowired ImportUploadService uploads;
    @Autowired ImportUploadRepository uploadRepository;
    @Autowired DocumentImportTaskRepository tasks;
    @Autowired StoredFileRepository storedFiles;
    @Autowired ImportReviewService reviews;
    @Autowired PublishImportService publisher;
    @Autowired LearningResourceRepository resources;
    @Autowired QuestionRepository questions;
    @Autowired SubjectService subjectService;
    @Autowired com.example.learning.admin.service.AdminWorkspaceService workspace;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean StoredFileService files;
    User owner, admin, other;
    AuthUser adminActor, ownerActor;
    final MockMultipartFile file = new MockMultipartFile("file", "review.pdf", "application/pdf", new byte[]{1,2,3,4});
    static final String QUESTIONS = """
            {"subject":"Example","chapters":[{"name":"Chapter","questions":[
            {"type":"JUDGE","content":"First","answer":"T","difficulty":3},
            {"type":"JUDGE","content":"Second","answer":"F","difficulty":3}]}]}
            """;
    static final String RESOURCE = """
            {"subject":"Example","title":"Learning notes","blocks":[{"title":"Basics","summary":"Summary","keyPoints":[],"examples":[]}]}
            """;

    @BeforeEach void setup() {
        owner = user("ROLE_USER"); admin = user("ROLE_ADMIN"); other = user("ROLE_USER");
        ownerActor = actor(owner); adminActor = actor(admin);
    }
    User user(String role) { return users.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username("subjectreview"), role)); }
    AuthUser actor(User user) { return TestPrincipals.user(user.getId(), user.getUsername(), user.getRole()); }
    org.springframework.security.core.Authentication httpAuth(AuthUser user) {
        return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(user, "test-token",
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(user.role())));
    }
    String name() { return "Review " + UUID.randomUUID().toString().substring(0, 12); }
    StartImportUploadRequest request(String name, ImportType type) {
        return new StartImportUploadRequest(UUID.randomUUID().toString(), "review.pdf", 4, type, null, null, name, "Basics");
    }
    DocumentImportTask ready(StartImportUploadRequest request) {
        var upload = uploads.start(owner.getId(), request);
        StoredFile stored = new StoredFile(); stored.setOwnerUserId(owner.getId()); stored.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        stored.setOriginalName("review.pdf"); stored.setStorageKey("subject-review/" + UUID.randomUUID());
        stored.setDetectedMediaType("application/pdf"); stored.setSizeBytes(4L); stored.setSha256("0".repeat(64));
        stored.setStatus(StoredFile.Status.SAFE); stored.setVisibility(StoredFile.Visibility.PRIVATE); stored = storedFiles.saveAndFlush(stored);
        when(files.uploadImportDocument(owner.getId(), file)).thenReturn(stored);
        when(files.requireSafeAndRetainForReference(stored.getId(), owner.getId(), StoredFile.Purpose.IMPORT_DOCUMENT, false)).thenReturn(stored);
        var accepted = uploads.upload(upload.id(), owner.getId(), file);
        var task = tasks.findById(accepted.taskId()).orElseThrow();
        task.setStatus(TaskStatus.REVIEWING); task.setAiResult(request.importType() == ImportType.QUESTION_BANK ? QUESTIONS : RESOURCE);
        task = tasks.saveAndFlush(task);
        var row = uploadRepository.findById(upload.id()).orElseThrow(); row.setStatus(ImportUpload.Status.DONE); uploadRepository.saveAndFlush(row);
        return task;
    }

    @Test void adminCreationAndUploadShareOneSubjectAndItsIdLinkedRoot() {
        String name = name();
        var subject = catalog.create(new CreateSubjectRequest("  " + name + "  ", null, 3), adminActor);
        var upload = uploads.start(admin.getId(), request(name.toUpperCase(Locale.ROOT), ImportType.QUESTION_BANK));
        assertEquals(subject.getId(), upload.subjectId()); assertNull(upload.subjectApplicationId());
        assertEquals(subject.getId(), categories.findFirstBySubjectIdAndParentIdIsNull(subject.getId()).orElseThrow().getSubjectId());
        assertEquals(1, subjects.findByNormalizedName(name.toLowerCase(Locale.ROOT)).size());
    }

    @Test void ordinaryUserCreatesOnlyPrivateApplicationAndCanUploadBeforeApproval() throws Exception {
        var request = request(name(), ImportType.QUESTION_BANK);
        var task = ready(request);
        assertNull(task.getSubjectId()); assertNotNull(task.getSubjectApplicationId());
        assertTrue(subjects.findByNormalizedName(request.newSubjectName().toLowerCase(Locale.ROOT)).isEmpty());
        assertEquals(SubjectApplication.Status.PENDING, applications.findById(task.getSubjectApplicationId()).orElseThrow().getStatus());
        mvc.perform(get("/api/subject-applications/" + task.getSubjectApplicationId()).with(authentication(httpAuth(actor(other)))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/subject-applications/" + task.getSubjectApplicationId()).with(authentication(httpAuth(ownerActor))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test void approvingQuestionsCreatesSubjectCategoryAndContentAtomicallyAndRetryReturnsSameResult() {
        var request = request(name(), ImportType.QUESTION_BANK); var task = ready(request);
        var approved = reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion(), null), adminActor);
        assertEquals(TaskStatus.PUBLISHED, approved.status()); assertNotNull(approved.subjectId());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM question WHERE source_stored_file_id=?", Integer.class, task.getStoredFileId()));
        assertEquals(approved.subjectId(), categories.findById(approved.categoryId()).orElseThrow().getSubjectId());
        assertEquals(approved.subjectId(), reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion(), null), adminActor).subjectId());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM question WHERE source_stored_file_id=?", Integer.class, task.getStoredFileId()));
        assertEquals(approved.subjectId(), uploads.start(owner.getId(), request).subjectId()); // Same UUID remains valid after target resolution.
    }

    @Test void resourceSubmissionUsesTheSameApprovalFlow() {
        var task = ready(request(name(), ImportType.LEARNING_RESOURCE));
        var approved = reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion(), null), adminActor);
        assertEquals(1, resources.countBySubjectIdAndStatus(approved.subjectId(), com.example.learning.resource.entity.ResourceStatus.PUBLISHED));
        reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion(), null), adminActor);
        assertEquals(1, resources.countBySubjectIdAndStatus(approved.subjectId(), com.example.learning.resource.entity.ResourceStatus.PUBLISHED));
    }

    @Test void administratorCanAssignAnApplicationToExistingSubject() {
        var subject = catalog.create(new CreateSubjectRequest(name(), null, null), adminActor);
        var task = ready(request(name(), ImportType.QUESTION_BANK));
        var approved = reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion(), subject.getId()), adminActor);
        assertEquals(subject.getId(), approved.subjectId());
        assertEquals(subject.getId(), applications.findById(task.getSubjectApplicationId()).orElseThrow().getSubjectId());
    }

    @Test void failureAfterWritingFirstQuestionRollsBackSubjectApplicationAndAllOutputs() {
        var request = request(name(), ImportType.QUESTION_BANK); var task = ready(request);
        task.setAiResult(QUESTIONS.replace("\"answer\":\"F\"", "\"answer\":\"" + "F".repeat(256) + "\""));
        task = tasks.saveAndFlush(task); final var failedTask = task;
        assertThrows(BusinessException.class, () -> reviews.approve(failedTask.getId(), new ReviewImportRequest(failedTask.getVersion(), null), adminActor));
        assertEquals(TaskStatus.REVIEWING, tasks.findById(task.getId()).orElseThrow().getStatus());
        assertEquals(SubjectApplication.Status.PENDING, applications.findById(task.getSubjectApplicationId()).orElseThrow().getStatus());
        assertTrue(subjects.findByNormalizedName(request.newSubjectName().toLowerCase(Locale.ROOT)).isEmpty());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM question WHERE source_stored_file_id=?", Integer.class, task.getStoredFileId()));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM subject_catalog_audit WHERE object_type='APPLICATION' AND object_id=? AND action='APPROVE'", Integer.class, task.getSubjectApplicationId()));
    }

    @Test void rejectAndResubmitKeepOriginalFileAndPreview() {
        var task = ready(request(name(), ImportType.QUESTION_BANK));
        var rejected = reviews.reject(task.getId(), new RejectImportRequest(task.getVersion(), "名称不准确"), adminActor);
        assertEquals(TaskStatus.REJECTED, rejected.status());
        var resubmitted = reviews.resubmit(task.getId(), new ResubmitImportRequest(rejected.version(), null, name(), null, "Revised"), ownerActor);
        var persisted = tasks.findById(task.getId()).orElseThrow();
        assertEquals(TaskStatus.REVIEWING, persisted.getStatus()); assertEquals(task.getStoredFileId(), persisted.getStoredFileId());
        assertEquals(QUESTIONS, persisted.getAiResult()); assertNull(persisted.getReviewReason());
        assertNotEquals(task.getSubjectApplicationId(), resubmitted.subjectApplicationId());
        assertEquals(SubjectApplication.Status.REJECTED, applications.findById(task.getSubjectApplicationId()).orElseThrow().getStatus());
        verify(files, times(1)).uploadImportDocument(owner.getId(), file);
    }

    @Test void nonAdminCannotApproveAndOriginalPublishEndpointCannotBypassPendingSubject() {
        var task = ready(request(name(), ImportType.QUESTION_BANK));
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BusinessException.class, () -> reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion(), null), ownerActor)).getErrorCode());
        assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class, () -> publisher.publishTask(task.getId(), admin.getId(), true)).getErrorCode());
        assertNull(tasks.findById(task.getId()).orElseThrow().getSubjectId());
    }

    @Test void staleVersionAndCrossOwnerResubmitAreRejected() {
        var task = ready(request(name(), ImportType.QUESTION_BANK));
        assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class, () -> reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion()+1, null), adminActor)).getErrorCode());
        var rejected = reviews.reject(task.getId(), new RejectImportRequest(task.getVersion(), "修订"), adminActor);
        assertEquals(ErrorCode.TASK_NOT_FOUND, assertThrows(BusinessException.class, () -> reviews.resubmit(task.getId(), new ResubmitImportRequest(rejected.version(), null, name(), null, null), actor(other))).getErrorCode());
    }

    @Test void simultaneousApprovalOfOneTaskProducesOnlyOneSet() throws Exception {
        var task = ready(request(name(), ImportType.QUESTION_BANK)); var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Long> approve = () -> { gate.await(); return reviews.approve(task.getId(), new ReviewImportRequest(task.getVersion(), null), adminActor).subjectId(); };
            var first = pool.submit(approve); var second = pool.submit(approve); gate.countDown();
            assertEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        }
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM question WHERE source_stored_file_id=?", Integer.class, task.getStoredFileId()));
    }

    @Test void concurrentSameNameCreationProducesOneSubjectAndRoot() throws Exception {
        String name = name(); var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Long> create = () -> { gate.await(); return catalog.create(new CreateSubjectRequest(name, null, null), adminActor).getId(); };
            var first = pool.submit(create); var second = pool.submit(create); gate.countDown();
            assertEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        }
        assertEquals(1, subjects.findByNormalizedName(name.toLowerCase(Locale.ROOT)).size());
    }

    @Test void twoPendingApplicationsForSameNameConvergeOnOneSubjectUnderConcurrentApproval() throws Exception {
        String name = name(); var firstTask = ready(request(name, ImportType.QUESTION_BANK));
        var secondTask = ready(request(name, ImportType.LEARNING_RESOURCE)); var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> { gate.await(); return reviews.approve(firstTask.getId(), new ReviewImportRequest(firstTask.getVersion(), null), adminActor).subjectId(); });
            var second = pool.submit(() -> { gate.await(); return reviews.approve(secondTask.getId(), new ReviewImportRequest(secondTask.getVersion(), null), adminActor).subjectId(); });
            gate.countDown(); assertEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        }
        assertEquals(1, subjects.findByNormalizedName(name.toLowerCase(Locale.ROOT)).size());
    }

    @Test void invalidTargetsAreExplicitlyRejectedAndDisabledSubjectIsNotRecreated() {
        var subject = catalog.create(new CreateSubjectRequest(name(), null, null), adminActor);
        assertThrows(BusinessException.class, () -> uploads.start(owner.getId(), new StartImportUploadRequest(UUID.randomUUID().toString(), "review.pdf", 4, ImportType.QUESTION_BANK, subject.getId(), null, name(), null)));
        assertThrows(BusinessException.class, () -> uploads.start(owner.getId(), request("   ", ImportType.QUESTION_BANK)));
        subject.setStatus(0); subjects.saveAndFlush(subject);
        assertEquals(ErrorCode.CONFLICT, assertThrows(BusinessException.class, () -> catalog.create(new CreateSubjectRequest(subject.getName(), null, null), adminActor)).getErrorCode());
    }

    @Test void retryingTheSameUploadUuidDoesNotCreateAnotherApplicationEvenConcurrently() throws Exception {
        var request = request(name(), ImportType.QUESTION_BANK); var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Long> start = () -> { gate.await(); return uploads.start(owner.getId(), request).subjectApplicationId(); };
            var first = pool.submit(start); var second = pool.submit(start); gate.countDown();
            assertEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        }
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM subject_application WHERE owner_user_id=?", Integer.class, owner.getId()));
    }

    @Test void httpAdminCreationAndReviewEndpointsEnforceRolesAndValidateInput() throws Exception {
        String body = "{\"name\":\"" + name() + "\"}";
        mvc.perform(post("/api/admin/subjects").contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/subjects").contentType("application/json").content(body).with(authentication(httpAuth(ownerActor)))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/subjects").contentType("application/json").content(body).with(authentication(httpAuth(adminActor)))).andExpect(status().isOk()).andExpect(jsonPath("$.data.name").exists());
        mvc.perform(post("/api/categories").contentType("application/json").content(body).with(authentication(httpAuth(ownerActor)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/import-reviews").with(authentication(httpAuth(ownerActor)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/import-reviews").param("status", "REVIEWING").with(authentication(httpAuth(adminActor)))).andExpect(status().isOk());
        mvc.perform(post("/api/import-uploads").contentType("application/json").content("{\"requestId\":\"" + UUID.randomUUID() + "\",\"fileName\":\"review.pdf\",\"sizeBytes\":4,\"importType\":\"QUESTION_BANK\"}")
                .with(authentication(httpAuth(ownerActor)))).andExpect(status().isBadRequest());
    }

    @Test void scopedCategoryChoicesAndEmptyAdminCourseRespectTheSubjectId() throws Exception {
        var first = catalog.create(new CreateSubjectRequest(name(), null, null), adminActor);
        var second = catalog.create(new CreateSubjectRequest(name(), null, null), adminActor);
        Long firstChild = catalog.category(first.getId(), "First chapter");
        Long secondChild = catalog.category(second.getId(), "Second chapter");
        var ids = subjectService.uploadCategoryIds(first.getId());
        assertTrue(ids.contains(firstChild)); assertFalse(ids.contains(secondChild));
        mvc.perform(get("/api/categories").param("subjectId", first.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].children[0].id").value(firstChild));
        var snapshot = workspace.snapshot();
        assertTrue(snapshot.courses().stream().filter(course -> course.id() == first.getId()).findFirst().orElseThrow()
                .chapters().stream().anyMatch(child -> child.id().equals(firstChild)));
        assertFalse(snapshot.unassignedCategories().stream().anyMatch(category -> category.id().equals(firstChild)));
    }

    @Test void addingAChapterToALegacySubjectPreservesExistingCategoryMembership() {
        Subject legacy = new Subject(); legacy.setName(name()); legacy.setSort(0); legacy.setStatus(1); legacy = subjects.saveAndFlush(legacy);
        var root = new com.example.learning.question.entity.Category(); root.setName(legacy.getName()); root.setSort(0); root = categories.saveAndFlush(root);
        var oldChild = new com.example.learning.question.entity.Category(); oldChild.setName("Old chapter"); oldChild.setSort(0); oldChild.setParentId(root.getId()); oldChild = categories.saveAndFlush(oldChild);
        Long newChild = catalog.category(legacy.getId(), "New chapter");
        var ids = subjectService.subjectCategoryIds(legacy.getId());
        assertTrue(ids.contains(root.getId())); assertTrue(ids.contains(oldChild.getId())); assertTrue(ids.contains(newChild));
        assertNull(categories.findById(root.getId()).orElseThrow().getSubjectId());
        assertEquals(legacy.getId(), categories.findById(newChild).orElseThrow().getSubjectId());
    }
}
