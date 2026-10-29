package com.example.learning.subject.service;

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
class SubjectQuestionCountIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired SubjectService service;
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
    @Test void publishingIntoCustomCategoryUpdatesListDetailAndHttpCountsImmediately() throws Exception {
        var task=task(subject,TaskStatus.REVIEWING,ImportType.QUESTION_BANK);
        task.setAiResult("""
                {"subject":"Example","chapters":[{"name":"Chapter","questions":[
                {"type":"JUDGE","content":"First","answer":"T","difficulty":3},
                {"type":"JUDGE","content":"Second","answer":"F","difficulty":3}]}]}
                """);tasks.saveAndFlush(task);
        assertEquals(0,service.getSubjectDetail(subject.getId()).questionCount());
        publisher.publishTask(task.getId(),owner.getId(),true);questions.flush();
        assertEquals(2,service.getSubjectDetail(subject.getId()).questionCount());
        assertEquals(1,service.getSubjectDetail(subject.getId()).questionSetCount());
        assertEquals(2,service.getAllSubjects().stream().filter(s->s.id().equals(subject.getId())).findFirst().orElseThrow().questionCount());
        assertEquals(2,sets.listBySubject(subject.getId()).getFirst().questionCount());
        mvc.perform(get("/api/subjects/"+subject.getId()).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(TestPrincipals.authentication(TestPrincipals.user(owner.getId(),owner.getUsername(),"ROLE_ADMIN"))))).andExpect(status().isOk()).andExpect(jsonPath("$.data.questionCount").value(2)).andExpect(jsonPath("$.data.questionSetCount").value(1));
        mvc.perform(get("/api/subjects")).andExpect(status().isOk()).andExpect(jsonPath("$.data[?(@.id == "+subject.getId()+")].questionCount").value(contains(2)));
    }
    @Test void setCountTracksNonemptyPublishedSetsAndHidesEmptyOrDeletedSets() {
        var first=task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK);question(first,1);question(first,1);
        var second=task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK);Question only=question(second,1);
        task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK); // Empty published set is hidden from the learner list.
        question(task(subject,TaskStatus.REVIEWING,ImportType.QUESTION_BANK),1);
        question(task(subject,TaskStatus.PUBLISHED,ImportType.LEARNING_RESOURCE),1);
        assertEquals(2,service.getSubjectDetail(subject.getId()).questionSetCount());
        assertEquals(3,service.getSubjectDetail(subject.getId()).questionCount());
        assertEquals(2,sets.listBySubject(subject.getId()).size());
        only.setStatus(0);questions.saveAndFlush(only);
        assertEquals(1,service.getSubjectDetail(subject.getId()).questionSetCount());
        assertEquals(2,service.getSubjectDetail(subject.getId()).questionCount());
        first.setStatus(TaskStatus.ARCHIVED);tasks.saveAndFlush(first);
        assertEquals(0,service.getSubjectDetail(subject.getId()).questionSetCount());
    }
    @Test void sharedCategoryAndSubjectRenameDoNotMisattributeQuestions() {
        var own=task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK);question(own,1);question(own,1);
        Subject other=subject("Other "+UUID.randomUUID());question(task(other,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK),1);
        // Even a matching category name must not import another subject's questions into this count.
        subject.setName(category.getName());subjects.saveAndFlush(subject);question(null,1);
        assertEquals(2,service.getSubjectDetail(subject.getId()).questionCount());assertEquals(1,service.getSubjectDetail(other.getId()).questionCount());
        subject.setName("Renamed "+UUID.randomUUID());subjects.saveAndFlush(subject);
        assertEquals(2,service.getSubjectDetail(subject.getId()).questionCount());
    }
    @Test void deletedQuestionsUnpublishedAndWrongTypeTasksAreExcluded() {
        var published=task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK);Question active=question(published,1);question(published,0);
        for(TaskStatus status:new TaskStatus[]{TaskStatus.REVIEWING,TaskStatus.ARCHIVED,TaskStatus.FAILED})question(task(subject,status,ImportType.QUESTION_BANK),1);
        question(task(subject,TaskStatus.PUBLISHED,ImportType.LEARNING_RESOURCE),1);
        assertEquals(1,service.getSubjectDetail(subject.getId()).questionCount());
        active.setStatus(0);questions.saveAndFlush(active);assertEquals(0,service.getSubjectDetail(subject.getId()).questionCount());
        active.setStatus(1);questions.saveAndFlush(active);published.setStatus(TaskStatus.ARCHIVED);tasks.saveAndFlush(published);
        assertEquals(0,service.getSubjectDetail(subject.getId()).questionCount());
    }
    @Test void publishedQuestionsInUnrelatedCategoryStillPreventSubjectDeletion() {
        question(task(subject,TaskStatus.PUBLISHED,ImportType.QUESTION_BANK),1);
        assertThrows(BusinessException.class,()->service.deleteSubject(subject.getId()));
        assertTrue(subjects.existsById(subject.getId()));
    }
    @Test void emptySubjectAndPublishedResourceCountsStayAccurate() {
        assertEquals(0,service.getSubjectDetail(subject.getId()).questionCount());
        LearningResource resource=new LearningResource();resource.setSubjectId(subject.getId());resource.setTitle("Count resource");resource.setStatus(ResourceStatus.PUBLISHED);resources.saveAndFlush(resource);
        assertEquals(1,service.getSubjectDetail(subject.getId()).resourceCount());
        resource.setStatus(ResourceStatus.PENDING);resources.saveAndFlush(resource);assertEquals(0,service.getSubjectDetail(subject.getId()).resourceCount());
    }
}
