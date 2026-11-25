package com.example.learning.document.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.*;
import com.example.learning.document.upload.*;
import com.example.learning.subject.repository.SubjectRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.concurrent.*;

/** Database claims and expiring leases own execution; the local map only bounds this instance's workers. */
@Component @Slf4j
@ConditionalOnProperty(name="app.import-upload.worker.enabled",havingValue="true",matchIfMissing=true)
public class ImportUploadWorker {
    private final ImportUploadService uploads;
    private final DocumentImportService imports;
    private final SubjectRepository subjects;
    private final ImportTaskAuditService audit;
    private final Executor executor;
    private final ImportTargetService targets;
    private final Map<Long,String> active=new ConcurrentHashMap<>();
    public ImportUploadWorker(ImportUploadService uploads,DocumentImportService imports,SubjectRepository subjects,
                              ImportTaskAuditService audit,@Qualifier("importUploadExecutor") Executor executor,ImportTargetService targets) {
        this.uploads=uploads;this.imports=imports;this.subjects=subjects;this.audit=audit;this.executor=executor;this.targets=targets;
    }
    @Scheduled(fixedDelay=5000,initialDelay=1000,scheduler="importUploadScheduler")
    public void dispatch() {
        active.forEach((id,token)->uploads.heartbeat(id,token));
        uploads.expire();
        while(active.size()<2) {
            String token=UUID.randomUUID().toString();Optional<ImportUpload> next=uploads.claimNext(token);
            if(next.isEmpty())return;
            ImportUpload item=next.get();active.put(item.getId(),token);
            try { executor.execute(()->process(item,token)); }
            catch(RuntimeException rejected) { active.remove(item.getId());uploads.requeue(item.getId(),token);throw rejected; }
        }
    }
    private void process(ImportUpload item,String token) {
        String stage="PARSE";
        try {
            if(!uploads.heartbeat(item.getId(),token))return;
            DocumentImportTask task=imports.getTaskForActor(item.getTaskId(),item.getOwnerUserId(),false);
            if(task.getStatus()==TaskStatus.REVIEWING||task.getStatus()==TaskStatus.PUBLISHED) {
                uploads.finish(item.getId(),token,true,null,null);return;
            }
            if(task.getStatus()!=TaskStatus.UPLOADED)throw new BusinessException(ErrorCode.CONFLICT,"导入任务状态已变化");
            imports.parseDocument(task.getId(),item.getOwnerUserId(),false);
            if(!uploads.heartbeat(item.getId(),token))return;
            task=imports.getTaskForActor(item.getTaskId(),item.getOwnerUserId(),false);
            if(task.getStatus()==TaskStatus.REVIEWING||task.getStatus()==TaskStatus.PUBLISHED) {
                uploads.finish(item.getId(),token,true,null,null);return;
            }
            stage="AI_EXTRACT";
            String name=targets.subjectName(task);
            imports.prepareAiExtract(task.getId(),item.getOwnerUserId(),false);
            imports.aiExtract(task.getId(),name);
            audit.record(task.getId(),item.getOwnerUserId(),"AI_EXTRACT_COMPLETE","AI_EXTRACTING","REVIEWING",null);
            uploads.finish(item.getId(),token,true,null,null);
        } catch(Exception cause) {
            log.error("Import upload processing failed, uploadId={}, stage={}",item.getId(),stage,cause);
            uploads.finish(item.getId(),token,false,stage,cause);
        } finally { active.remove(item.getId()); }
    }
}
