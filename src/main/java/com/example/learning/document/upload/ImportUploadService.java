package com.example.learning.document.upload;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.*;
import com.example.learning.document.entity.*;
import com.example.learning.document.service.DocumentImportService;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import static com.example.learning.document.upload.ImportUpload.Status.*;

@Service @Slf4j
public class ImportUploadService {
    private final ImportUploadRepository repository;
    private final SubjectRepository subjects;
    private final CategoryRepository categories;
    private final StoredFileService files;
    private final DocumentImportService imports;
    private final TransactionTemplate transactions;
    @Value("${app.upload.max-import-bytes:20971520}") private long maxBytes;

    public ImportUploadService(ImportUploadRepository repository,SubjectRepository subjects,CategoryRepository categories,
                               StoredFileService files,DocumentImportService imports,PlatformTransactionManager manager) {
        this.repository=repository;this.subjects=subjects;this.categories=categories;this.files=files;this.imports=imports;
        this.transactions=new TransactionTemplate(manager);
    }

    public ImportUploadVO start(Long owner,StartImportUploadRequest request) {
        if(request.sizeBytes()>maxBytes) throw new BusinessException(ErrorCode.PARAM_ERROR,"单个文件超过上传上限，请按章节拆分后上传");
        if(!request.fileName().toLowerCase(Locale.ROOT).matches(".*\\.(pdf|docx?|pptx?)$"))
            throw new BusinessException(ErrorCode.PARAM_ERROR,"请选择 PDF、Word 或 PPT 文件");
        Subject subject=subjects.findById(request.subjectId()).orElseThrow(()->new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        if(!Integer.valueOf(1).equals(subject.getStatus())) throw new BusinessException(ErrorCode.PARAM_ERROR,"请选择启用中的学科");
        if(request.categoryId()!=null&&!categories.existsById(request.categoryId())) throw new BusinessException(ErrorCode.PARAM_ERROR,"资料分类不存在，请重新选择");
        Optional<ImportUpload> existing=repository.findByOwnerUserIdAndRequestId(owner,request.requestId());
        if(existing.isPresent()) return sameRequest(existing.get(),request);
        try {
            ImportUpload saved=transactions.execute(tx->{
                ImportUpload item=new ImportUpload();item.setOwnerUserId(owner);item.setRequestId(request.requestId());
                item.setFileName(request.fileName());item.setSizeBytes(request.sizeBytes());item.setImportType(request.importType());
                item.setSubjectId(request.subjectId());item.setCategoryId(request.categoryId());item.setStatus(UPLOADING);
                item.setLeaseUntil(LocalDateTime.now().plusMinutes(10));return repository.saveAndFlush(item);
            });
            return view(Objects.requireNonNull(saved));
        } catch(DataIntegrityViolationException conflict) {
            return sameRequest(repository.findByOwnerUserIdAndRequestId(owner,request.requestId()).orElseThrow(()->conflict),request);
        }
    }
    private ImportUploadVO sameRequest(ImportUpload item,StartImportUploadRequest request) {
        if(!item.getFileName().equals(request.fileName())||item.getSizeBytes()!=request.sizeBytes()
                ||item.getImportType()!=request.importType()||!Objects.equals(item.getSubjectId(),request.subjectId())
                ||!Objects.equals(item.getCategoryId(),request.categoryId()))
            throw new BusinessException(ErrorCode.CONFLICT,"该上传编号已用于另一份资料，请重新发起上传");
        return view(item);
    }
    public ImportUploadVO upload(Long id,Long owner,MultipartFile file) {
        ImportUpload item=owned(id,owner);
        if(item.getTaskId()!=null) return view(item);
        String token=UUID.randomUUID().toString();LocalDateTime now=LocalDateTime.now();
        if(repository.claim(id,UPLOADING,VERIFYING,token,now.plusMinutes(15),now)!=1)
            throw new BusinessException(ErrorCode.CONFLICT,"该上传正在处理或已结束，请查看上传历史");
        try {
            if(file==null||file.isEmpty()||file.getSize()!=item.getSizeBytes())
                throw new BusinessException(ErrorCode.PARAM_ERROR,"文件与上传记录不一致，请重新上传");
            // Keep an unreferenced temporary stored-file row if the later task transaction fails.
            StoredFile stored=files.uploadImportDocument(owner,file);
            transactions.executeWithoutResult(tx->{
                DocumentImportTask task=imports.createTask(item.getFileName(),stored.getId(),item.getImportType(),item.getSubjectId(),item.getCategoryId(),owner);
                if(repository.attachTask(id,token,task.getId(),VERIFYING,QUEUED,LocalDateTime.now())!=1)
                    throw new BusinessException(ErrorCode.CONFLICT,"上传记录已变化，请查看历史状态");
            });
            return view(owned(id,owner));
        } catch(Exception cause) {
            String message=publicFailure(cause,"UPLOAD");
            repository.finish(id,token,VERIFYING,FAILED,message,"UPLOAD",LocalDateTime.now());
            if(cause instanceof BusinessException business) throw new BusinessException(business.getErrorCode(),message);
            log.error("Upload failed, uploadId={}",id,cause);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR,message);
        }
    }
    public ImportUploadVO interrupted(Long id,Long owner) {
        owned(id,owner);
        repository.interrupted(id,owner,UPLOADING,FAILED,"文件传输中断，请重新选择文件上传",LocalDateTime.now());
        return view(owned(id,owner));
    }
    public ImportUpload owned(Long id,Long owner) {
        return repository.findByIdAndOwnerUserId(id,owner).orElseThrow(()->new BusinessException(ErrorCode.NOT_FOUND,"上传记录不存在"));
    }
    public ImportUploadVO detail(Long id,Long owner) { return view(owned(id,owner)); }

    public PageResult<ImportUploadVO> history(Long owner,int page,int size,String keyword,Long subjectId,String group) {
        Specification<ImportUpload> filter=(root,query,cb)->{
            List<Predicate> where=new ArrayList<>();where.add(cb.equal(root.get("ownerUserId"),owner));
            if(subjectId!=null) where.add(cb.equal(root.get("subjectId"),subjectId));
            if(keyword!=null&&!keyword.isBlank()) {
                String escaped=keyword.trim().toLowerCase(Locale.ROOT).replace("\\","\\\\").replace("%","\\%").replace("_","\\_");
                where.add(cb.like(cb.lower(root.get("fileName")),"%"+escaped+"%",'\\'));
            }
            if(!"ALL".equals(group)) {
                List<ImportUpload.Status> phases=switch(group) {
                    case "ACTIVE"->List.of(UPLOADING,VERIFYING,QUEUED,RUNNING);
                    case "DONE"->List.of(DONE); case "FAILED"->List.of(FAILED);
                    default->throw new BusinessException(ErrorCode.PARAM_ERROR,"上传状态筛选无效");
                };
                List<TaskStatus> legacyStates=switch(group) {
                    case "ACTIVE"->List.of(TaskStatus.UPLOADED,TaskStatus.PARSING,TaskStatus.AI_EXTRACTING);
                    case "DONE"->List.of(TaskStatus.REVIEWING,TaskStatus.PUBLISHED,TaskStatus.ARCHIVED);
                    default->List.of(TaskStatus.FAILED);
                };
                var oldTasks=query.subquery(Long.class);var task=oldTasks.from(DocumentImportTask.class);
                oldTasks.select(task.get("id")).where(task.get("status").in(legacyStates));
                where.add(cb.or(root.get("status").in(phases),cb.and(cb.equal(root.get("status"),LEGACY),root.get("taskId").in(oldTasks))));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<ImportUpload> records=repository.findAll(filter,PageRequest.of(page-1,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.desc("id"))));
        return PageResult.of(views(records.getContent()),records.getTotalElements(),page,size);
    }
    public ImportUploadVO view(ImportUpload item) { return views(List.of(item)).getFirst(); }
    private List<ImportUploadVO> views(List<ImportUpload> items) {
        Set<Long> taskIds=items.stream().map(ImportUpload::getTaskId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long,ImportUploadRepository.TaskSummary> tasks=taskIds.isEmpty()?Map.of():repository.taskSummaries(taskIds).stream().collect(Collectors.toMap(ImportUploadRepository.TaskSummary::getId,Function.identity()));
        Set<Long> subjectIds=items.stream().map(ImportUpload::getSubjectId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long,String> names=subjectIds.isEmpty()?Map.of():subjects.findAllById(subjectIds).stream().collect(Collectors.toMap(Subject::getId,Subject::getName));
        return items.stream().map(item->{
            var task=item.getTaskId()==null?null:tasks.get(item.getTaskId());String status=item.getStatus().name();String error=item.getErrorMessage();
            boolean canPreview=false;
            if(task!=null) {
                if(item.getStatus()==DONE||item.getStatus()==LEGACY||item.getStatus()==RUNNING) status=task.getStatus().name();
                if(task.getStatus()==TaskStatus.FAILED&&error==null) error=task.getErrorMessage();
                canPreview=List.of(TaskStatus.REVIEWING,TaskStatus.PUBLISHED,TaskStatus.ARCHIVED).contains(task.getStatus());
            }
            return new ImportUploadVO(item.getId(),item.getRequestId(),item.getFileName(),item.getSizeBytes(),item.getImportType(),item.getSubjectId(),item.getSubjectId()==null?"未指定学科":names.getOrDefault(item.getSubjectId(),"学科已移除"),item.getCategoryId(),status,item.getStatus().name(),item.getTaskId(),canPreview,error,item.getFailureStage(),item.getCreatedAt(),item.getUpdatedAt());
        }).toList();
    }
    public Optional<ImportUpload> claimNext(String token) {
        Optional<ImportUpload> next=repository.findFirstByStatusOrderByIdAsc(QUEUED);if(next.isEmpty())return Optional.empty();
        LocalDateTime now=LocalDateTime.now();
        return repository.claim(next.get().getId(),QUEUED,RUNNING,token,now.plusMinutes(2),now)==1?repository.findById(next.get().getId()):Optional.empty();
    }
    public boolean heartbeat(Long id,String token) {
        LocalDateTime now=LocalDateTime.now();return repository.heartbeat(RUNNING,id,token,now.plusMinutes(2),now)==1;
    }
    public void finish(Long id,String token,boolean success,String stage,Throwable cause) {
        repository.finish(id,token,RUNNING,success?DONE:FAILED,success?null:publicFailure(cause,stage),success?null:stage,LocalDateTime.now());
    }
    public void requeue(Long id,String token) { repository.finish(id,token,RUNNING,QUEUED,null,null,LocalDateTime.now()); }
    public void expire() {
        LocalDateTime now=LocalDateTime.now();
        repository.expire(FAILED,"UPLOAD",List.of(UPLOADING,VERIFYING),now,"文件上传中断或超时，请重新上传");
        repository.expire(FAILED,"PROCESS",List.of(RUNNING),now,"处理因服务中断而结束，请重新上传");
    }
    private String publicFailure(Throwable cause,String stage) {
        if("UPLOAD".equals(stage)&&cause instanceof BusinessException business) return business.getMessage();
        return switch(stage) {
            case "PARSE"->"文档解析失败，请检查文件是否损坏、加密或内容为空";
            case "AI_EXTRACT"->"AI 整理失败，请稍后重新上传";
            default->"文件处理失败，请稍后重新上传";
        };
    }
}
