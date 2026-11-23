package com.example.learning.admin.service;
import com.example.learning.admin.dto.AdminWorkspaceVO;
import com.example.learning.config.CacheConfig;
import org.springframework.cache.CacheManager;
import com.example.learning.document.upload.*;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.document.entity.*;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.document.service.PublishImportService;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.question.entity.*;
import com.example.learning.question.repository.*;
import com.example.learning.questionset.service.QuestionSetService;
import com.example.learning.resource.entity.*;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.example.learning.support.*;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.contains;

@SpringBootTest(properties={"app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-contexts","app.security.password.pwned-check-enabled=false","app.import-upload.worker.enabled=false"})
@AutoConfigureMockMvc @Transactional
class AdminWorkspaceIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired AdminWorkspaceService service;
    @Autowired CacheManager cache;
    @Autowired org.mybatis.spring.SqlSessionTemplate sql;
    @Autowired ImportUploadRepository uploads;
    @Autowired SubjectRepository subjects;
    @Autowired QuestionRepository questions;
    @Autowired CategoryRepository categories;
    @Autowired DocumentImportTaskRepository tasks;
    @Autowired StoredFileRepository files;
    @Autowired UserRepository users;
    @Autowired PublishImportService publisher;
    @Autowired QuestionSetService sets;
    @Autowired LearningResourceRepository resources;
    @Autowired MockMvc mvc;
    Subject subject;Category category;User owner;
    @BeforeEach void setup() {
        clearCache();
        owner=users.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username("countowner"),"ROLE_ADMIN"));
        subject=subject("Subject "+UUID.randomUUID());
        category=new Category();category.setName("Custom chapter "+UUID.randomUUID().toString().substring(0,8));category.setSort(0);category=categories.saveAndFlush(category);
    }
    Subject subject(String name) {
        Subject item=new Subject();item.setName(name);item.setSort(0);item.setStatus(1);return subjects.saveAndFlush(item);
    }
    DocumentImportTask task(Subject target,TaskStatus status,ImportType type) {
        StoredFile file=new StoredFile();file.setOwnerUserId(owner.getId());file.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        file.setOriginalName("count-test.pdf");file.setStorageKey("count-tests/"+UUID.randomUUID());file.setDetectedMediaType("application/pdf");
        file.setSizeBytes(4L);file.setSha256("0".repeat(64));file.setStatus(StoredFile.Status.SAFE);file.setVisibility(StoredFile.Visibility.PRIVATE);file=files.saveAndFlush(file);
        DocumentImportTask item=new DocumentImportTask();item.setOwnerUserId(owner.getId());item.setStoredFileId(file.getId());
        item.setSubjectId(target.getId());item.setCategoryId(category.getId());item.setFileName("count-test.pdf");item.setImportType(type);item.setStatus(status);
        return tasks.saveAndFlush(item);
    }
    Question question(DocumentImportTask task,int status) {
        Question q=new Question();q.setCategoryId(category.getId());q.setSourceStoredFileId(task==null?null:task.getStoredFileId());
        q.setType(QuestionType.JUDGE);q.setContent("Integration count question");q.setAnswer("T");q.setDifficulty(3);q.setStatus(status);return questions.saveAndFlush(q);
    }

    AdminWorkspaceVO snapshot() { sql.clearCache(); return service.snapshot(); }
    @AfterEach void clearCache() { cache.getCache(CacheConfig.CACHE_CATEGORIES).clear(); }
    AdminWorkspaceVO.Course course(AdminWorkspaceVO snapshot, Subject target) {
        return snapshot.courses().stream().filter(c->c.id()==target.getId()).findFirst().orElseThrow();
    }
    @Test void stableIdsSharedCategoriesAndRenameKeepCounts() {
        var published=task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK);
        question(published,1);question(published,1);question(published,0);
        Subject other=subject("Other "+UUID.randomUUID());question(task(other,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK),1);
        question(task(subject,TaskStatus.REVIEWING,ImportType.QUESTION_BANK),1);
        question(task(subject,TaskStatus.PUBLISHED,ImportType.LEARNING_RESOURCE),1);question(null,1);
        subject.setName("Renamed "+UUID.randomUUID());subjects.saveAndFlush(subject);
        var result=snapshot();var own=course(result,subject);
        assertEquals(subject.getName(),own.name());assertEquals(2,own.questionCount());
        assertEquals(category.getId(),own.chapters().getFirst().id());assertEquals(2,own.chapters().getFirst().questionCount());
        assertEquals(1,course(result,other).questionCount());
        assertTrue(result.unassignedCategories().stream().noneMatch(c->c.id().equals(category.getId())));
    }
    @Test void emptyCoursesUnassignedCategoriesAndUnrelatedChildrenStayCorrect() {
        Subject empty=subject("Empty "+UUID.randomUUID());
        Category ownChild=new Category();ownChild.setName("Empty child");ownChild.setParentId(category.getId());ownChild.setSort(1);ownChild=categories.saveAndFlush(ownChild);
        Category otherChild=new Category();otherChild.setName("Other course child");otherChild.setParentId(category.getId());otherChild.setSort(2);otherChild=categories.saveAndFlush(otherChild);
        question(task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK),1);
        Subject other=subject("Other "+UUID.randomUUID());var q=question(task(other,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK),1);q.setCategoryId(otherChild.getId());questions.saveAndFlush(q);
        Category unassigned=new Category();unassigned.setName("Unassigned");unassigned.setSort(3);unassigned=categories.saveAndFlush(unassigned);
        var result=snapshot();assertEquals(0,course(result,empty).questionCount());assertTrue(course(result,empty).chapters().isEmpty());
        var chapter=course(result,subject).chapters().getFirst();assertEquals(1,chapter.children().size());assertEquals(ownChild.getId(),chapter.children().getFirst().id());
        assertEquals(otherChild.getId(),course(result,other).chapters().getFirst().id());
        final Long unassignedId=unassigned.getId();assertTrue(result.unassignedCategories().stream().anyMatch(c->c.id().equals(unassignedId)));
    }
    void upload(ImportUpload.Status status, Long taskId) {
        var row=new ImportUpload();row.setOwnerUserId(owner.getId());row.setRequestId(UUID.randomUUID().toString());row.setFileName("upload.pdf");row.setSizeBytes(4);row.setImportType(ImportType.QUESTION_BANK);row.setSubjectId(subject.getId());row.setStatus(status);row.setTaskId(taskId);uploads.saveAndFlush(row);
    }
    @Test void pendingImportsDeduplicateWorkflowAndRecentRowsUseSafeMetadata() {
        long baseline = snapshot().pendingImportCount();
        var active=task(subject,TaskStatus.REVIEWING,ImportType.QUESTION_BANK);
        upload(ImportUpload.Status.RUNNING,active.getId());upload(ImportUpload.Status.UPLOADING,null);upload(ImportUpload.Status.FAILED,null);upload(ImportUpload.Status.DONE,null);
        assertEquals(baseline+2,snapshot().pendingImportCount());
        for(int i=0;i<6;i++) {var t=task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK);question(t,1);t.setFileName("recent-"+i+".pdf");t.setAiResult("private extracted source");tasks.saveAndFlush(t);}
        var result=snapshot();assertEquals(5,result.recentImports().size());assertEquals("recent-5.pdf",result.recentImports().getFirst().fileName());assertEquals(1,result.recentImports().getFirst().questionCount());
        active.setStatus(TaskStatus.FAILED);tasks.saveAndFlush(active);assertEquals(baseline+1,snapshot().pendingImportCount());
    }
    org.springframework.security.core.Authentication httpIdentity(String role) {
        return new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                TestPrincipals.user(owner.getId(),owner.getUsername(),role), "test-token",
                org.springframework.security.core.authority.AuthorityUtils.createAuthorityList(role));
    }
    @Test void endpointAllowsOnlyAdministrators() throws Exception {
        mvc.perform(get("/api/admin/workspace")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/workspace").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(httpIdentity("ROLE_USER")))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/workspace").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(httpIdentity("ROLE_ADMIN")))).andExpect(status().isOk()).andExpect(jsonPath("$.data.courses").isArray()).andExpect(jsonPath("$.data.pendingImportCount").isNumber());
    }
}
