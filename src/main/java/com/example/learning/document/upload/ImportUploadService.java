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
    private final com.example.learning.subject.service.SubjectCatalogService catalog;
    private final com.example.learning.subject.repository.SubjectApplicationRepository applications;
    private final com.example.learning.user.repository.UserRepository users;
    private final com.example.learning.document.repository.DocumentImportTaskRepository tasks;
    @Value("${app.upload.max-import-bytes:20971520}") private long maxBytes;

    public ImportUploadService(ImportUploadRepository repository,SubjectRepository subjects,CategoryRepository categories,
                               StoredFileService files,DocumentImportService imports,PlatformTransactionManager manager,
                               com.example.learning.subject.service.SubjectCatalogService catalog,
                               com.example.learning.subject.repository.SubjectApplicationRepository applications,
                               com.example.learning.user.repository.UserRepository users,
                               com.example.learning.document.repository.DocumentImportTaskRepository tasks) {
        this.repository=repository;this.subjects=subjects;this.categories=categories;this.files=files;this.imports=imports;
        this.transactions=new TransactionTemplate(manager);
        this.catalog=catalog;this.applications=applications;this.users=users;this.tasks=tasks;
    }

    public ImportUploadVO start(Long owner,StartImportUploadRequest request) {
        if(request.sizeBytes()>maxBytes) throw new BusinessException(ErrorCode.PARAM_ERROR,"单个文件超过上传上限，请按章节拆分后上传");
        validateFileExtension(request.fileName(),request.importType());
        validateTarget(request.subjectId(),request.newSubjectName(),request.categoryId(),request.newCategoryName());
        if(request.categoryId()!=null&&!categories.existsById(request.categoryId())) throw new BusinessException(ErrorCode.PARAM_ERROR,"资料分类不存在，请重新选择");
        Optional<ImportUpload> existing=repository.findByOwnerUserIdAndRequestId(owner,request.requestId());
        if(existing.isPresent()) return sameRequest(existing.get(),request);
        try {
            ImportUpload saved=transactions.execute(tx->{
                ImportUpload item=new ImportUpload();item.setOwnerUserId(owner);item.setRequestId(request.requestId());
                item.setRequestFingerprint(fingerprint(request));
                item.setFileName(request.fileName());item.setSizeBytes(request.sizeBytes());item.setImportType(request.importType());
                Long subjectId=request.subjectId();
                String newName=trim(request.newSubjectName());
                if(newName!=null) {
                    var user=users.findById(owner).orElseThrow(()->new BusinessException(ErrorCode.UNAUTHORIZED));
                    if("ROLE_ADMIN".equals(user.getRole())) {
                        var actor=new com.example.learning.security.AuthUser(owner,user.getUsername(),user.getRole(),null,null);
                        subjectId=catalog.create(new com.example.learning.subject.dto.CreateSubjectRequest(newName,null,null),actor).getId();
                    } else item.setSubjectApplicationId(catalog.apply(newName,owner).getId());
                } else catalog.enabled(subjectId);
                validateCategory(subjectId,request.categoryId());
                item.setRequestedSubjectName(newName);item.setRequestedCategoryName(trim(request.newCategoryName()));
                item.setSubjectId(subjectId);item.setCategoryId(request.categoryId());item.setStatus(UPLOADING);
                item.setLeaseUntil(LocalDateTime.now().plusMinutes(10));return repository.saveAndFlush(item);
            });
            return view(Objects.requireNonNull(saved));
        } catch(DataIntegrityViolationException conflict) {
            return sameRequest(repository.findByOwnerUserIdAndRequestId(owner,request.requestId()).orElseThrow(()->conflict),request);
        }
    }
    private ImportUploadVO sameRequest(ImportUpload item,StartImportUploadRequest request) {
        if(item.getRequestFingerprint()!=null) {
            if(!item.getRequestFingerprint().equals(fingerprint(request)))
                throw new BusinessException(ErrorCode.CONFLICT,"该上传编号已用于另一份资料，请重新发起上传");
            return view(item);
        }
        if(!item.getFileName().equals(request.fileName())||item.getSizeBytes()!=request.sizeBytes()
                ||item.getImportType()!=request.importType()
                ||(trim(request.newSubjectName())==null&&!Objects.equals(item.getSubjectId(),request.subjectId()))
                ||!Objects.equals(item.getRequestedSubjectName(),trim(request.newSubjectName()))
                ||!Objects.equals(item.getRequestedCategoryName(),trim(request.newCategoryName()))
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
                // Re-read the target inside the transaction; it may have changed since the transfer began.
                ImportUpload current=owned(id,owner);
                if(current.getSubjectId()!=null) catalog.enabled(current.getSubjectId());
                DocumentImportTask task=imports.createTask(current.getFileName(),stored.getId(),current.getImportType(),current.getSubjectId(),current.getCategoryId(),owner);
                task.setSubjectApplicationId(current.getSubjectApplicationId());
                task.setRequestedCategoryName(current.getRequestedCategoryName());tasks.saveAndFlush(task);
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
    public ImportUploadVO retry(Long id,Long owner,RetryImportUploadRequest request) {
        ImportUpload item=owned(id,owner);
        List<ImportUpload.Status> allowed;
        if(item.getStatus()==FAILED) {
            allowed=List.of(FAILED);
        } else if(item.getStatus()==LEGACY&&item.getTaskId()!=null) {
            DocumentImportTask legacyTask=tasks.findById(item.getTaskId())
                    .orElseThrow(()->new BusinessException(ErrorCode.CONFLICT,"仅失败的上传记录支持重新上传"));
            if(legacyTask.getStatus()!=TaskStatus.FAILED)
                throw new BusinessException(ErrorCode.CONFLICT,"仅失败的上传记录支持重新上传");
            allowed=List.of(LEGACY);
        } else {
            throw new BusinessException(ErrorCode.CONFLICT,"仅失败的上传记录支持重新上传");
        }
        if(item.getSubjectId()!=null) catalog.enabled(item.getSubjectId());
        String nextName=request==null?null:trim(request.fileName());
        Long nextSize=request==null?null:request.sizeBytes();
        boolean hasNewFile=nextName!=null||nextSize!=null;
        if(hasNewFile) {
            if(nextName==null||nextSize==null||nextSize<=0)
                throw new BusinessException(ErrorCode.PARAM_ERROR,"请提供有效的文件名称和大小");
            if(nextSize>maxBytes) throw new BusinessException(ErrorCode.PARAM_ERROR,"单个文件超过上传上限，请按章节拆分后上传");
            validateFileExtension(nextName,item.getImportType());
            LocalDateTime now=LocalDateTime.now();
            if(repository.resetForUploadRetry(id,owner,allowed,nextName,nextSize,UPLOADING,now.plusMinutes(10),now)!=1)
                throw new BusinessException(ErrorCode.CONFLICT,"上传记录状态已变化，请刷新后重试");
            return view(owned(id,owner));
        }
        if(item.getTaskId()!=null) {
            transactions.executeWithoutResult(tx->{
                DocumentImportTask task=tasks.findByIdForUpdate(item.getTaskId())
                        .orElseThrow(()->new BusinessException(ErrorCode.CONFLICT,"原导入任务不存在，请重新选择文件上传"));
                if(task.getStoredFileId()==null)
                    throw new BusinessException(ErrorCode.CONFLICT,"原文件已不可用，请重新选择文件上传");
                if(task.getStatus()!=TaskStatus.FAILED)
                    throw new BusinessException(ErrorCode.CONFLICT,"导入任务状态已变化，请刷新查看");
                task.setStatus(TaskStatus.UPLOADED);
                task.setErrorMessage(null);
                tasks.saveAndFlush(task);
                if(repository.resetForQueueRetry(id,owner,allowed,QUEUED,LocalDateTime.now())!=1)
                    throw new BusinessException(ErrorCode.CONFLICT,"上传记录状态已变化，请刷新后重试");
            });
            return view(owned(id,owner));
        }
        if(item.getSizeBytes()<=0||item.getSizeBytes()>maxBytes)
            throw new BusinessException(ErrorCode.PARAM_ERROR,"单个文件超过上传上限，请按章节拆分后上传");
        validateFileExtension(item.getFileName(),item.getImportType());
        LocalDateTime now=LocalDateTime.now();
        if(repository.resetForUploadRetry(id,owner,allowed,item.getFileName(),item.getSizeBytes(),UPLOADING,now.plusMinutes(10),now)!=1)
            throw new BusinessException(ErrorCode.CONFLICT,"上传记录状态已变化，请刷新后重试");
        return view(owned(id,owner));
    }
    public void delete(Long id,Long owner) {
        ImportUpload item=owned(id,owner);
        if(item.getStatus()==VERIFYING||item.getStatus()==RUNNING)
            throw new BusinessException(ErrorCode.CONFLICT,"该上传记录正在后台处理，请稍候完成后再删除");
        int deleted=repository.deleteOwnedIfNotBusy(id,owner,List.of(VERIFYING,RUNNING));
        if(deleted!=1&&repository.findByIdAndOwnerUserId(id,owner).isPresent())
            throw new BusinessException(ErrorCode.CONFLICT,"该上传记录正在后台处理，请稍候完成后再删除");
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
                    case "DONE"->List.of(TaskStatus.REVIEWING,TaskStatus.REJECTED,TaskStatus.PUBLISHED,TaskStatus.ARCHIVED);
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
        Set<Long> applicationIds=items.stream().map(ImportUpload::getSubjectApplicationId).filter(Objects::nonNull).collect(Collectors.toSet());
        var applicationMap=applications.findAllById(applicationIds).stream().collect(Collectors.toMap(com.example.learning.subject.entity.SubjectApplication::getId,Function.identity()));
        return items.stream().map(item->{
            var task=item.getTaskId()==null?null:tasks.get(item.getTaskId());String status=item.getStatus().name();String error=item.getErrorMessage();
            boolean canPreview=false;
            if(task!=null) {
                if(item.getStatus()==DONE||item.getStatus()==LEGACY||item.getStatus()==RUNNING) status=task.getStatus().name();
                if(task.getStatus()==TaskStatus.FAILED&&error==null) error=task.getErrorMessage();
                canPreview=List.of(TaskStatus.REVIEWING,TaskStatus.REJECTED,TaskStatus.PUBLISHED,TaskStatus.ARCHIVED).contains(task.getStatus());
            }
            var application=applicationMap.get(item.getSubjectApplicationId());
            String subjectName=item.getSubjectId()==null?(item.getRequestedSubjectName()==null?"未指定学科":item.getRequestedSubjectName()):names.getOrDefault(item.getSubjectId(),"学科已移除");
            return new ImportUploadVO(item.getId(),item.getRequestId(),item.getFileName(),item.getSizeBytes(),item.getImportType(),item.getSubjectId(),subjectName,item.getCategoryId(),status,item.getStatus().name(),item.getTaskId(),canPreview,error,item.getFailureStage(),item.getCreatedAt(),item.getUpdatedAt(),item.getSubjectApplicationId(),application==null?null:application.getStatus().name(),item.getRequestedCategoryName(),task==null?null:task.getReviewReason());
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
    public static String trim(String value) { return value==null||value.isBlank()?null:value.strip(); }
    private static String fingerprint(StartImportUploadRequest request) {
        // Length framing preserves exact field boundaries without delimiter collisions.
        var values=java.util.Arrays.asList(request.fileName(),String.valueOf(request.sizeBytes()),request.importType().name(),
                String.valueOf(request.subjectId()),String.valueOf(request.categoryId()),trim(request.newSubjectName()),trim(request.newCategoryName()));
        StringBuilder framed=new StringBuilder();
        values.forEach(value->framed.append(value==null?-1:value.length()).append(':').append(value==null?"":value));
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(framed.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private static void validateFileExtension(String fileName,ImportType importType) {
        String lower=fileName==null?"":fileName.toLowerCase(Locale.ROOT);
        if(importType==ImportType.LEARNING_RESOURCE) {
            if(!lower.matches(".*\\.(pdf|docx?|pptx?|md|markdown)$"))
                throw new BusinessException(ErrorCode.PARAM_ERROR,"请选择 PDF、Word、PPT 或 Markdown (.md) 文件");
            return;
        }
        if(lower.matches(".*\\.(md|markdown)$"))
            throw new BusinessException(ErrorCode.PARAM_ERROR,"Markdown 文件仅支持作为「学习资源」直接导入，请切换资料类型为学习资源");
        if(!lower.matches(".*\\.(pdf|docx?|pptx?)$"))
            throw new BusinessException(ErrorCode.PARAM_ERROR,"请选择 PDF、Word 或 PPT 文件");
    }
    public static void validateTarget(Long subjectId,String newSubjectName,Long categoryId,String newCategoryName) {
        if((subjectId==null)==(trim(newSubjectName)==null)) throw new BusinessException(ErrorCode.PARAM_ERROR,"请选择已有学科或填写新学科名称，二选一");
        if(newSubjectName!=null) com.example.learning.subject.service.SubjectCatalogService.name(newSubjectName);
        if(newCategoryName!=null) com.example.learning.subject.service.SubjectCatalogService.name(newCategoryName);
        if(categoryId!=null&&trim(newCategoryName)!=null) throw new BusinessException(ErrorCode.PARAM_ERROR,"分类 ID 与新分类名称不能同时提交");
        if(subjectId==null&&categoryId!=null) throw new BusinessException(ErrorCode.PARAM_ERROR,"新学科请填写新分类名称，或留空按章节分类");
    }
    public void validateCategory(Long subjectId,Long categoryId) {
        if(categoryId==null) return;
        var category=categories.findById(categoryId).orElseThrow(()->new BusinessException(ErrorCode.PARAM_ERROR,"资料分类不存在"));
        // Old unassigned/shared categories remain compatible; all newly scoped categories enforce their subject ID.
        if(category.getSubjectId()!=null&&!Objects.equals(category.getSubjectId(),subjectId))
            throw new BusinessException(ErrorCode.PARAM_ERROR,"分类不属于所选学科");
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
