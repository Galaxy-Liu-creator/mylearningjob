package com.example.learning.document.upload;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.*;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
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
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static com.example.learning.document.upload.ImportUpload.Status.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

@SpringBootTest(properties={"app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-contexts","app.security.password.pwned-check-enabled=false","app.import-upload.worker.enabled=false"})
@AutoConfigureMockMvc
class ImportUploadIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired ImportUploadService service;
    @Autowired ImportUploadRepository repository;
    @Autowired UserRepository users;
    @Autowired SubjectRepository subjects;
    @Autowired StoredFileRepository storedFiles;
    @Autowired DocumentImportTaskRepository tasks;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired org.springframework.context.ApplicationContext context;
    @MockitoBean StoredFileService files;
    User owner,other;Subject subject;
    final MockMultipartFile file=new MockMultipartFile("file","sample.pdf","application/pdf",new byte[]{1,2,3,4});
    @BeforeEach void setup() {
        owner=users.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username("uploadowner"),"ROLE_USER"));
        other=users.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username("uploadother"),"ROLE_USER"));
        subject=new Subject();subject.setName("Upload verification "+UUID.randomUUID());subject.setSort(1);subject.setStatus(1);subject=subjects.saveAndFlush(subject);
    }
    StartImportUploadRequest request(String key) { return new StartImportUploadRequest(key,"sample.pdf",4,ImportType.QUESTION_BANK,subject.getId(),null); }
    ImportUploadVO start() { return service.start(owner.getId(),request(UUID.randomUUID().toString())); }
    StoredFile safeFile() {
        StoredFile stored=new StoredFile();stored.setOwnerUserId(owner.getId());stored.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        stored.setOriginalName("sample.pdf");stored.setStorageKey("verification/"+UUID.randomUUID());stored.setDetectedMediaType("application/pdf");stored.setSizeBytes(4L);stored.setSha256("0".repeat(64));
        stored.setStatus(StoredFile.Status.SAFE);stored.setVisibility(StoredFile.Visibility.PRIVATE);stored.setExpiresAt(LocalDateTime.now().plusDays(2));stored=storedFiles.saveAndFlush(stored);
        when(files.uploadImportDocument(owner.getId(),file)).thenReturn(stored);
        when(files.requireSafeAndRetainForReference(stored.getId(),owner.getId(),StoredFile.Purpose.IMPORT_DOCUMENT,false)).thenReturn(stored);
        return stored;
    }
    @Test void existingScheduledJobsCannotBlockUploadLeaseHeartbeats() {
        assertNotSame(context.getBean("taskScheduler"),context.getBean("importUploadScheduler"));
        assertInstanceOf(org.springframework.scheduling.TaskScheduler.class,context.getBean("taskScheduler"));
    }
    @Test void sameRequestIsPersistentlyIdempotentAndChangedPayloadIsRejected() {
        var request=request(UUID.randomUUID().toString());var first=service.start(owner.getId(),request);
        assertEquals(first.id(),service.start(owner.getId(),request).id());
        var changed=new StartImportUploadRequest(request.requestId(),"other.pdf",4,request.importType(),request.subjectId(),null);
        assertEquals(ErrorCode.CONFLICT,assertThrows(BusinessException.class,()->service.start(owner.getId(),changed)).getErrorCode());
        assertEquals(1,service.history(owner.getId(),1,10,"",null,"ALL").total());
    }
    @Test void simultaneousCreationUsesDatabaseUniqueKey() throws Exception {
        var request=request(UUID.randomUUID().toString());var start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<Long> create=()->{start.await();return service.start(owner.getId(),request).id();};
            var one=pool.submit(create);var two=pool.submit(create);start.countDown();assertEquals(one.get(20,TimeUnit.SECONDS),two.get(20,TimeUnit.SECONDS));
        }
        assertEquals(1,service.history(owner.getId(),1,10,"",null,"ALL").total());
    }
    @Test void ownerHistoryAndAllObjectOperationsAreIsolated() {
        var item=start();service.start(other.getId(),request(UUID.randomUUID().toString()));
        assertEquals(1,service.history(owner.getId(),1,10,"",null,"ALL").total());
        assertEquals(item.id(),service.history(owner.getId(),1,10,"",null,"ALL").records().getFirst().id());
        assertEquals(ErrorCode.NOT_FOUND,assertThrows(BusinessException.class,()->service.detail(item.id(),other.getId())).getErrorCode());
        assertThrows(BusinessException.class,()->service.upload(item.id(),other.getId(),file));
        assertThrows(BusinessException.class,()->service.interrupted(item.id(),other.getId()));
        assertEquals(UPLOADING,repository.findById(item.id()).orElseThrow().getStatus());
    }
    @Test void fileAndTaskBecomeAQueuedDurableJobAndDuplicatePostDoesNotUploadTwice() {
        var item=start();var stored=safeFile();var result=service.upload(item.id(),owner.getId(),file);
        assertEquals("QUEUED",result.phase());assertNotNull(result.taskId());
        assertEquals(stored.getId(),tasks.findById(result.taskId()).orElseThrow().getStoredFileId());
        assertEquals(result.taskId(),service.upload(item.id(),owner.getId(),file).taskId());verify(files,times(1)).uploadImportDocument(owner.getId(),file);
    }
    @Test void failedFileUploadSurvivesTransactionFailureAndIsFilterable() {
        var item=start();when(files.uploadImportDocument(owner.getId(),file)).thenThrow(new BusinessException(ErrorCode.PARAM_ERROR,"文件内容与类型不匹配"));
        assertThrows(BusinessException.class,()->service.upload(item.id(),owner.getId(),file));
        var failed=service.detail(item.id(),owner.getId());assertEquals("FAILED",failed.status());assertEquals("UPLOAD",failed.failureStage());assertTrue(failed.errorMessage().contains("不匹配"));
        assertEquals(1,service.history(owner.getId(),1,10,"sample",subject.getId(),"FAILED").total());
    }
    @Test void failedTaskLinkRollsBackTaskButKeepsTemporaryFileAndFailureRecord() {
        var item=start();var stored=safeFile();String trigger="upload_guard_"+UUID.randomUUID().toString().replace("-","");
        jdbc.execute("CREATE TRIGGER "+trigger+" BEFORE UPDATE ON import_upload FOR EACH ROW BEGIN IF NEW.task_id IS NOT NULL AND OLD.task_id IS NULL AND NEW.owner_user_id="+owner.getId()+" THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='test-only upload link rejection'; END IF; END");
        try {
            assertThrows(BusinessException.class,()->service.upload(item.id(),owner.getId(),file));
            assertFalse(tasks.existsByStoredFileId(stored.getId()));assertNotNull(storedFiles.findById(stored.getId()).orElseThrow().getExpiresAt());
            assertEquals("FAILED",service.detail(item.id(),owner.getId()).status());
        } finally { jdbc.execute("DROP TRIGGER "+trigger); }
    }
    @Test void databaseClaimIsExclusiveAndWrongLeaseCannotFinish() throws Exception {
        var item=start();safeFile();service.upload(item.id(),owner.getId(),file);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<Integer> claim=()->repository.claim(item.id(),QUEUED,RUNNING,UUID.randomUUID().toString(),LocalDateTime.now().plusMinutes(2),LocalDateTime.now());
            var one=pool.submit(claim);var two=pool.submit(claim);assertEquals(1,one.get()+two.get());
        }
        assertEquals(0,repository.finish(item.id(),"wrong",RUNNING,DONE,null,null,LocalDateTime.now()));
        var leased=repository.findById(item.id()).orElseThrow();assertTrue(service.heartbeat(item.id(),leased.getLeaseOwner()));
    }
    @Test void browserInterruptionCannotOverwriteAcceptedServerWork() {
        var item=start();repository.claim(item.id(),UPLOADING,VERIFYING,UUID.randomUUID().toString(),LocalDateTime.now().plusMinutes(2),LocalDateTime.now());
        assertEquals("VERIFYING",service.interrupted(item.id(),owner.getId()).phase());
    }
    @Test void stalledUploadAndExpiredWorkerLeaseBecomeTraceableFailures() {
        var item=start();var row=repository.findById(item.id()).orElseThrow();row.setLeaseUntil(LocalDateTime.now().minusMinutes(1));repository.saveAndFlush(row);
        service.expire();assertEquals("FAILED",service.detail(item.id(),owner.getId()).status());
        assertNotNull(service.detail(item.id(),owner.getId()).errorMessage());
        var job=start();safeFile();service.upload(job.id(),owner.getId(),file);repository.claim(job.id(),QUEUED,RUNNING,"lost-worker",LocalDateTime.now().minusMinutes(1),LocalDateTime.now());
        service.expire();assertEquals("PROCESS",service.detail(job.id(),owner.getId()).failureStage());
    }
    @Test void completedHistoryTracksPublishedStateWithoutAnotherJob() {
        var item=start();safeFile();var accepted=service.upload(item.id(),owner.getId(),file);repository.claim(item.id(),QUEUED,RUNNING,"worker",LocalDateTime.now().plusMinutes(2),LocalDateTime.now());
        var task=tasks.findById(accepted.taskId()).orElseThrow();task.setStatus(TaskStatus.REVIEWING);tasks.saveAndFlush(task);service.finish(item.id(),"worker",true,null,null);
        assertTrue(service.detail(item.id(),owner.getId()).canPreview());task=tasks.findById(accepted.taskId()).orElseThrow();task.setStatus(TaskStatus.PUBLISHED);tasks.saveAndFlush(task);
        assertEquals("PUBLISHED",service.detail(item.id(),owner.getId()).status());assertEquals(0,repository.claim(item.id(),QUEUED,RUNNING,"another",LocalDateTime.now().plusMinutes(2),LocalDateTime.now()));
    }
    @Test void authenticatedMultipartCreatesDurableOwnerHistory() throws Exception {
        var item=start();safeFile();var identity=TestPrincipals.user(owner.getId(),owner.getUsername(),"ROLE_USER");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/import-uploads/"+item.id()+"/file")
                .file(file).with(authentication(TestPrincipals.authentication(identity))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.phase").value("QUEUED"));
        mvc.perform(get("/api/import-uploads").with(authentication(TestPrincipals.authentication(identity))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.total").value(1))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.records[0].fileName").value("sample.pdf"));
    }
    @Test void anonymousAndCrossAccountHttpAccessAreDenied() throws Exception {
        var item=start();mvc.perform(get("/api/import-uploads")).andExpect(status().isUnauthorized());
        var identity=TestPrincipals.user(other.getId(),other.getUsername(),"ROLE_USER");
        mvc.perform(get("/api/import-uploads/"+item.id()).with(authentication(TestPrincipals.authentication(identity)))).andExpect(status().isNotFound());
    }
}
