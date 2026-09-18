package com.example.learning.security.http;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.file.service.FileStorage;
import com.example.learning.resource.entity.LearningResource;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.JwtTokenProvider;
import com.example.learning.security.session.AuthSessionService;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestDataNames;
import com.example.learning.support.TestPrincipals;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false",
        "management.health.mail.enabled=false",
        "app.upload.clamav.enabled=false",
        "app.upload.clamav.required=false",
        "app.upload.cleanup.dry-run=true"
})
@AutoConfigureMockMvc
class FileSecurityHttpIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    private static final Path STORAGE_ROOT = createStorageRoot();

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private StoredFileRepository storedFileRepository;
    @Autowired private DocumentImportTaskRepository taskRepository;
    @Autowired private LearningResourceRepository resourceRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private FileStorage fileStorage;
    @Autowired private AuthSessionService authSessionService;
    @Autowired private JwtTokenProvider jwtTokenProvider;

    @DynamicPropertySource
    static void storageProperties(DynamicPropertyRegistry registry) {
        registry.add("app.upload.dir", () -> STORAGE_ROOT.toString());
    }

    @AfterAll
    static void removeStorageRoot() throws IOException {
        if (!Files.exists(STORAGE_ROOT)) return;
        try (var paths = Files.walk(STORAGE_ROOT)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    @Test
    @Transactional
    void privateImportFileEnforcesOwnerReviewerAdminAndStateMatrix() throws Exception {
        User owner = user("fileowner", "ROLE_USER");
        User other = user("fileother", "ROLE_USER");
        User reviewer = user("filereviewer", "ROLE_REVIEWER");
        User admin = user("fileadmin", "ROLE_ADMIN");
        StoredFile file = storedFile(owner, StoredFile.Purpose.IMPORT_DOCUMENT, StoredFile.Visibility.PRIVATE,
                "integration/private-document.pdf");

        DocumentImportTask task = new DocumentImportTask();
        task.setOwnerUserId(owner.getId());
        task.setStoredFileId(file.getId());
        task.setFileName("private-document.pdf");
        task.setFileType("application/pdf");
        task.setImportType(ImportType.QUESTION_BANK);
        task.setStatus(TaskStatus.UPLOADED);
        taskRepository.saveAndFlush(task);

        mockMvc.perform(get("/api/files/{id}/download", file.getId()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/files/{id}/download", file.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        mockMvc.perform(get("/api/files/{id}/download", file.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/files/{id}/download", file.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(reviewer)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/files/{id}/download", file.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(admin)))
                .andExpect(status().isOk());

        file.setStatus(StoredFile.Status.QUARANTINED);
        storedFileRepository.saveAndFlush(file);
        mockMvc.perform(get("/api/files/{id}/download", file.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    @Test
    @Transactional
    void anonymousPublicRouteOnlyServesSafePublishedImages() throws Exception {
        User owner = user("imageowner", "ROLE_USER");
        StoredFile image = storedFile(owner, StoredFile.Purpose.IMAGE,
                StoredFile.Visibility.PUBLISHED_PUBLIC, "integration/public-image.png");
        image.setDetectedMediaType("image/png");
        storedFileRepository.saveAndFlush(image);

        mockMvc.perform(get("/api/public/files/{id}", image.getId()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("inline")));

        image.setVisibility(StoredFile.Visibility.PRIVATE);
        storedFileRepository.saveAndFlush(image);
        mockMvc.perform(get("/api/public/files/{id}", image.getId()))
                .andExpect(status().isNotFound());

        image.setVisibility(StoredFile.Visibility.PUBLISHED_PUBLIC);
        image.setStatus(StoredFile.Status.REJECTED);
        storedFileRepository.saveAndFlush(image);
        mockMvc.perform(get("/api/public/files/{id}", image.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    @Transactional
    void draftResourceIs404ForOtherUsersButEditableByOwnerAndReviewRoles() throws Exception {
        User owner = user("resourceowner", "ROLE_USER");
        User other = user("resourceother", "ROLE_USER");
        User reviewer = user("resourcereviewer", "ROLE_REVIEWER");
        User admin = user("resourceadmin", "ROLE_ADMIN");

        DocumentImportTask task = new DocumentImportTask();
        task.setOwnerUserId(owner.getId());
        task.setFileName("resource.pdf");
        task.setImportType(ImportType.LEARNING_RESOURCE);
        task.setStatus(TaskStatus.REVIEWING);
        task = taskRepository.saveAndFlush(task);

        LearningResource resource = new LearningResource();
        resource.setSubjectId(1L);
        resource.setTaskId(task.getId());
        resource.setTitle("draft resource");
        resource.setStatus(ResourceStatus.PENDING);
        resource = resourceRepository.saveAndFlush(resource);

        mockMvc.perform(get("/api/resources/{id}", resource.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40402));
        mockMvc.perform(get("/api/resources/{id}", resource.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canEdit").value(true));
        mockMvc.perform(get("/api/resources/{id}", resource.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(reviewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canEdit").value(true));
        mockMvc.perform(get("/api/resources/{id}", resource.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canEdit").value(true));

        mockMvc.perform(put("/api/resources/{id}", resource.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other))
                        .contentType("application/json")
                        .content("{\"title\":\"forbidden edit\",\"summary\":null}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        resource.setStatus(ResourceStatus.PUBLISHED);
        resourceRepository.saveAndFlush(resource);
        mockMvc.perform(get("/api/resources/{id}", resource.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canEdit").value(false));
    }

    @Test
    @Transactional
    void importPreviewEnforcesOwnerReviewRoleVersionAndArchivedState() throws Exception {
        User owner = user("importowner", "ROLE_USER");
        User other = user("importother", "ROLE_USER");
        User reviewer = user("importreviewer", "ROLE_REVIEWER");
        User admin = user("importadmin", "ROLE_ADMIN");
        Subject subject = new Subject();
        subject.setName("HTTP integration subject " + owner.getId());
        subject.setStatus(1);
        subject.setSort(0);
        subject = subjectRepository.saveAndFlush(subject);
        StoredFile file = storedFile(owner, StoredFile.Purpose.IMPORT_DOCUMENT, StoredFile.Visibility.PRIVATE,
                "integration/import-preview-" + owner.getId() + ".pdf");

        DocumentImportTask task = new DocumentImportTask();
        task.setOwnerUserId(owner.getId());
        task.setStoredFileId(file.getId());
        task.setFileName("preview.pdf");
        task.setFileType("application/pdf");
        task.setImportType(ImportType.QUESTION_BANK);
        task.setSubjectId(subject.getId());
        task.setStatus(TaskStatus.REVIEWING);
        task.setAiResult("{\"chapters\":[]}");
        task = taskRepository.saveAndFlush(task);

        mockMvc.perform(get("/api/import-tasks/{id}/preview", task.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canEdit").value(true))
                .andExpect(jsonPath("$.data.canPublish").value(false));
        mockMvc.perform(get("/api/import-tasks/{id}/preview", task.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/import-tasks/{id}/preview", task.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(reviewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canPublish").value(true));
        mockMvc.perform(get("/api/import-tasks/{id}/preview", task.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canPublish").value(true));

        long expectedVersion = task.getVersion();
        mockMvc.perform(patch("/api/import-tasks/{id}/preview", task.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(owner))
                        .contentType("application/json")
                        .content("{\"version\":" + expectedVersion + ",\"aiResult\":\"{\\\"chapters\\\":[]}\"}"))
                .andExpect(status().isOk());

        task.setStatus(TaskStatus.ARCHIVED);
        taskRepository.saveAndFlush(task);
        mockMvc.perform(patch("/api/import-tasks/{id}/preview", task.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(owner))
                        .contentType("application/json")
                        .content("{\"version\":" + task.getVersion() + ",\"aiResult\":\"{}\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
        mockMvc.perform(get("/api/import-tasks").param("subjectId", subject.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    private User user(String prefix, String role) {
        return userRepository.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username(prefix), role));
    }

    private StoredFile storedFile(User owner, StoredFile.Purpose purpose, StoredFile.Visibility visibility,
                                  String storageKey) {
        fileStorage.storeAs(new MockMultipartFile("file", "sample.bin", "application/octet-stream",
                "integration-content".getBytes()), storageKey);
        StoredFile file = new StoredFile();
        file.setOwnerUserId(owner.getId());
        file.setPurpose(purpose);
        file.setOriginalName("sample.bin");
        file.setStorageKey(storageKey);
        file.setDetectedMediaType("application/pdf");
        file.setSizeBytes(19L);
        file.setSha256("0".repeat(64));
        file.setStatus(StoredFile.Status.SAFE);
        file.setVisibility(visibility);
        return storedFileRepository.saveAndFlush(file);
    }

    private String token(User user) {
        String sid = java.util.UUID.randomUUID().toString();
        authSessionService.createWithSid(sid, user.getId(), "refresh-" + user.getId(),
                Duration.ofDays(1), "127.0.0.1", "integration-test");
        return "Bearer " + jwtTokenProvider.createAccessToken(user.getId(), user.getUsername(), user.getRole(),
                user.getSessionVersion(), sid);
    }

    private static Path createStorageRoot() {
        try {
            return Files.createTempDirectory("learning-file-http-");
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
