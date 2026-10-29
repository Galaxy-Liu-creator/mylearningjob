package com.example.learning.document.service;

import com.example.learning.document.entity.*;
import com.example.learning.document.upload.*;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ImportUploadWorkerTest {
    @Test void acceptedFileRunsParseAndAiWithoutAnyBrowserPolling() {
        ImportUploadService uploads=mock(ImportUploadService.class);DocumentImportService imports=mock(DocumentImportService.class);
        SubjectRepository subjects=mock(SubjectRepository.class);ImportTaskAuditService audit=mock(ImportTaskAuditService.class);
        var item=new ImportUpload();item.setId(1L);item.setTaskId(21L);item.setOwnerUserId(7L);item.setSubjectId(3L);
        var task=new DocumentImportTask();task.setId(21L);task.setStatus(TaskStatus.UPLOADED);var subject=new Subject();subject.setName("网络");
        when(uploads.claimNext(anyString())).thenReturn(Optional.of(item),Optional.empty());when(uploads.heartbeat(eq(1L),anyString())).thenReturn(true);
        when(imports.getTaskForActor(21L,7L,false)).thenReturn(task);when(subjects.findById(3L)).thenReturn(Optional.of(subject));
        new ImportUploadWorker(uploads,imports,subjects,audit,Runnable::run).dispatch();
        verify(imports).parseDocument(21L,7L,false);verify(imports).aiExtract(21L,"网络");verify(uploads).finish(eq(1L),anyString(),eq(true),isNull(),isNull());
    }
    @Test void parserFailureIsRecordedAndDoesNotInvokeAi() {
        ImportUploadService uploads=mock(ImportUploadService.class);DocumentImportService imports=mock(DocumentImportService.class);
        var item=new ImportUpload();item.setId(1L);item.setTaskId(21L);item.setOwnerUserId(7L);var task=new DocumentImportTask();task.setId(21L);task.setStatus(TaskStatus.UPLOADED);
        when(uploads.claimNext(anyString())).thenReturn(Optional.of(item),Optional.empty());when(uploads.heartbeat(eq(1L),anyString())).thenReturn(true);
        when(imports.getTaskForActor(21L,7L,false)).thenReturn(task);doThrow(new RuntimeException("parser failure")).when(imports).parseDocument(21L,7L,false);
        new ImportUploadWorker(uploads,imports,mock(SubjectRepository.class),mock(ImportTaskAuditService.class),Runnable::run).dispatch();
        verify(uploads).finish(eq(1L),anyString(),eq(false),eq("PARSE"),any());verify(imports,never()).aiExtract(anyLong(),anyString());
    }
}
