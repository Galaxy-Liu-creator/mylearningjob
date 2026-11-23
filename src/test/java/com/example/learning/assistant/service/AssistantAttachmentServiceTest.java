package com.example.learning.assistant.service;

import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AttachmentUploadVO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.service.DocumentParserService;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 助教附件学科绑定与越权拦截单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AssistantAttachmentServiceTest {

    private static final Long USER_ID = 10L;
    private static final Long SUBJECT_A = 1L;
    private static final Long SUBJECT_B = 2L;

    @Mock private FileStorage fileStorage;
    @Mock private StoredFileService storedFileService;
    @Mock private DocumentParserService documentParserService;
    @Mock private SubjectRepository subjectRepository;

    private AssistantAttachmentService service;

    @BeforeEach
    void setUp() {
        service = new AssistantAttachmentService(fileStorage, storedFileService, documentParserService, subjectRepository);
    }

    @Test
    void upload_withEnabledSubjectId_passesSubjectIdToStoredFileService() {
        Subject subject = new Subject();
        subject.setId(SUBJECT_A);
        subject.setStatus(1);
        when(subjectRepository.findById(SUBJECT_A)).thenReturn(Optional.of(subject));

        StoredFile saved = new StoredFile();
        saved.setId(55L);
        saved.setSubjectId(SUBJECT_A);
        saved.setOriginalName("note.png");
        saved.setDetectedMediaType("image/png");
        saved.setSizeBytes(128L);
        MockMultipartFile file = new MockMultipartFile("file", "note.png", "image/png", new byte[]{1, 2, 3});
        when(storedFileService.uploadAssistantAttachment(USER_ID, SUBJECT_A, file)).thenReturn(saved);

        AttachmentUploadVO vo = service.upload(USER_ID, SUBJECT_A, file);

        assertEquals(55L, vo.id());
        assertEquals("image", vo.kind());
        verify(storedFileService).uploadAssistantAttachment(USER_ID, SUBJECT_A, file);
    }

    @Test
    void upload_withDisabledSubject_throwsSubjectNotFound() {
        Subject disabled = new Subject();
        disabled.setId(SUBJECT_A);
        disabled.setStatus(0);
        when(subjectRepository.findById(SUBJECT_A)).thenReturn(Optional.of(disabled));
        MockMultipartFile file = new MockMultipartFile("file", "note.png", "image/png", new byte[]{1, 2, 3});

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.upload(USER_ID, SUBJECT_A, file));
        assertEquals(ErrorCode.SUBJECT_NOT_FOUND, ex.getErrorCode());
        verifyNoInteractions(storedFileService);
    }

    @Test
    void buildContext_crossSubjectAttachment_throwsForbiddenExplicitly() {
        StoredFile stored = new StoredFile();
        stored.setId(55L);
        stored.setOwnerUserId(USER_ID);
        stored.setSubjectId(SUBJECT_A);
        stored.setDetectedMediaType("image/png");
        stored.setStorageKey("assistant/10/a.png");
        when(storedFileService.requireSafe(55L, USER_ID, StoredFile.Purpose.ASSISTANT_ATTACHMENT, false))
                .thenReturn(stored);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.buildContext(USER_ID, SUBJECT_B,
                        List.of(new AskRequest.AttachmentRef(55L, "/api/files/55/download", "a.png"))));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("不属于当前学科"));
        verifyNoInteractions(fileStorage);
    }

    @Test
    void buildContext_sameSubjectOrLegacyUnboundAttachment_succeeds() {
        StoredFile bound = new StoredFile();
        bound.setId(55L);
        bound.setOwnerUserId(USER_ID);
        bound.setSubjectId(SUBJECT_A);
        bound.setDetectedMediaType("image/png");
        bound.setStorageKey("assistant/10/a.png");
        when(storedFileService.requireSafe(55L, USER_ID, StoredFile.Purpose.ASSISTANT_ATTACHMENT, false))
                .thenReturn(bound);

        StoredFile legacy = new StoredFile();
        legacy.setId(56L);
        legacy.setOwnerUserId(USER_ID);
        legacy.setSubjectId(null);
        legacy.setDetectedMediaType("image/png");
        legacy.setStorageKey("assistant/10/legacy.png");
        when(storedFileService.requireSafe(56L, USER_ID, StoredFile.Purpose.ASSISTANT_ATTACHMENT, false))
                .thenReturn(legacy);

        when(fileStorage.load(any())).thenReturn(new ByteArrayResource("hi".getBytes(StandardCharsets.UTF_8)));

        var ctx = service.buildContext(USER_ID, SUBJECT_A, List.of(
                new AskRequest.AttachmentRef(55L, "/api/files/55/download", "a.png"),
                new AskRequest.AttachmentRef(56L, "/api/files/56/download", "legacy.png")));

        assertEquals(2, ctx.images().size());
        assertTrue(ctx.text().contains("a.png"));
        assertTrue(ctx.text().contains("legacy.png"));
    }
}
