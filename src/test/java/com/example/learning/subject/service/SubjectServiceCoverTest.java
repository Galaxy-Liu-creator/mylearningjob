package com.example.learning.subject.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.question.service.QuestionService;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.security.AuthUser;
import com.example.learning.subject.dto.SubjectVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubjectServiceCoverTest {

    private static final Long SUBJECT_ID = 7L;
    private static final AuthUser ADMIN = new AuthUser(1L, "admin", "ROLE_ADMIN", "jti", null);

    @Mock private SubjectRepository subjectRepository;
    @Mock private QuestionRepository questionRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private QuestionService questionService;
    @Mock private LearningResourceRepository resourceRepository;
    @Mock private StoredFileService storedFileService;

    private SubjectService service;

    @BeforeEach
    void setUp() {
        service = new SubjectService(subjectRepository, questionRepository, categoryRepository, questionService,
                resourceRepository, storedFileService);
    }

    @Test
    void legacyOrExternalCoverIsNeverReturnedToClient() {
        Subject subject = subject("https://cdn.example.test/course.png");
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(subject));
        when(categoryRepository.findFirstByNameAndParentIdIsNull(subject.getName())).thenReturn(Optional.empty());

        SubjectVO result = service.getSubjectDetail(SUBJECT_ID);

        assertNull(result.coverUrl());
    }

    @Test
    void bindsSafePrivateImageAndGeneratesOnlyControlledPublicRoute() {
        Subject subject = subject(null);
        StoredFile file = safeImage(42L, StoredFile.Visibility.PRIVATE);
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(subject));
        when(storedFileService.requireSafe(42L, ADMIN.id(), StoredFile.Purpose.IMAGE, true)).thenReturn(file);
        when(storedFileService.updatePublication(42L, true, "SUBJECT_COVER", SUBJECT_ID, "课程负责人确认", ADMIN))
                .thenReturn(new StoredFileService.PublicationResult(42L, StoredFile.Visibility.PUBLISHED_PUBLIC,
                        "/api/public/files/42"));
        when(subjectRepository.save(any(Subject.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(categoryRepository.findFirstByNameAndParentIdIsNull(subject.getName())).thenReturn(Optional.empty());

        SubjectVO result = service.updateCover(SUBJECT_ID, 42L, "课程负责人确认", ADMIN);

        assertEquals("/api/public/files/42", result.coverUrl());
        assertEquals("/api/public/files/42", subject.getCoverUrl());
        verify(storedFileService).updatePublication(42L, true, "SUBJECT_COVER", SUBJECT_ID, "课程负责人确认", ADMIN);
    }

    @Test
    void rejectsImageAlreadyPublishedForAnotherBusinessReference() {
        Subject subject = subject(null);
        StoredFile file = safeImage(43L, StoredFile.Visibility.PUBLISHED_PUBLIC);
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(subject));
        when(storedFileService.requireSafe(43L, ADMIN.id(), StoredFile.Purpose.IMAGE, true)).thenReturn(file);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.updateCover(SUBJECT_ID, 43L, "不应重用", ADMIN));

        assertEquals(ErrorCode.INVALID_OPERATION, error.getErrorCode());
    }

    @Test
    void revokingCoverRequiresExclusiveReferenceThenRevokesPublicFile() {
        Subject subject = subject("/api/public/files/42");
        StoredFile file = safeImage(42L, StoredFile.Visibility.PUBLISHED_PUBLIC);
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(subject));
        when(subjectRepository.existsByCoverUrlAndIdNot("/api/public/files/42", SUBJECT_ID)).thenReturn(false);
        when(storedFileService.isCurrentPublicationForReference(42L, "SUBJECT_COVER", SUBJECT_ID)).thenReturn(true);
        when(storedFileService.requireSafe(42L, ADMIN.id(), StoredFile.Purpose.IMAGE, true)).thenReturn(file);
        when(storedFileService.updatePublication(42L, false, "SUBJECT_COVER", SUBJECT_ID, "课程下线", ADMIN))
                .thenReturn(new StoredFileService.PublicationResult(42L, StoredFile.Visibility.PRIVATE, null));
        when(subjectRepository.save(any(Subject.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(categoryRepository.findFirstByNameAndParentIdIsNull(subject.getName())).thenReturn(Optional.empty());

        SubjectVO result = service.updateCover(SUBJECT_ID, null, "课程下线", ADMIN);

        assertNull(result.coverUrl());
        verify(storedFileService).updatePublication(42L, false, "SUBJECT_COVER", SUBJECT_ID, "课程下线", ADMIN);
    }

    @Test
    void refusesToRevokeCoverWhenPublicationAuditDoesNotBelongToSubject() {
        Subject subject = subject("/api/public/files/42");
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(subject));
        when(subjectRepository.existsByCoverUrlAndIdNot("/api/public/files/42", SUBJECT_ID)).thenReturn(false);
        when(storedFileService.isCurrentPublicationForReference(42L, "SUBJECT_COVER", SUBJECT_ID)).thenReturn(false);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.updateCover(SUBJECT_ID, null, "无法确认", ADMIN));

        assertEquals(ErrorCode.INVALID_OPERATION, error.getErrorCode());
    }

    private Subject subject(String coverUrl) {
        Subject subject = new Subject();
        subject.setId(SUBJECT_ID);
        subject.setName("测试学科");
        subject.setSort(1);
        subject.setStatus(1);
        subject.setCoverUrl(coverUrl);
        return subject;
    }

    private StoredFile safeImage(Long id, StoredFile.Visibility visibility) {
        StoredFile file = new StoredFile();
        file.setId(id);
        file.setOwnerUserId(ADMIN.id());
        file.setPurpose(StoredFile.Purpose.IMAGE);
        file.setStatus(StoredFile.Status.SAFE);
        file.setVisibility(visibility);
        return file;
    }
}
