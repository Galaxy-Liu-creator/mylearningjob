package com.example.learning.document.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.subject.entity.SubjectApplication;
import com.example.learning.subject.repository.SubjectApplicationRepository;
import com.example.learning.subject.service.SubjectCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service @RequiredArgsConstructor
public class ImportTargetService {
    private final SubjectCatalogService catalog;
    private final SubjectApplicationRepository applications;
    private final CategoryRepository categories;
    private final com.example.learning.subject.repository.SubjectRepository subjects;

    public String subjectName(DocumentImportTask task) {
        if (task.getSubjectId() != null) return subjects.findById(task.getSubjectId())
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND)).getName();
        if (task.getSubjectApplicationId() != null) return application(task).getName();
        throw new BusinessException(ErrorCode.PARAM_ERROR, "导入任务缺少学科归属");
    }

    public SubjectApplication application(DocumentImportTask task) {
        return applications.findById(task.getSubjectApplicationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "学科申请不存在"));
    }

    /** Called within the publication transaction; an unapproved application never creates public data. */
    public void preparePublication(DocumentImportTask task) {
        if (task.getSubjectId() == null)
            throw new BusinessException(ErrorCode.CONFLICT, "请先由管理员审核学科申请");
        catalog.enabled(task.getSubjectId());
        if (task.getSubjectApplicationId() != null) {
            var application = application(task);
            if (application.getStatus() != SubjectApplication.Status.APPROVED
                    || !task.getSubjectId().equals(application.getSubjectId()))
                throw new BusinessException(ErrorCode.CONFLICT, "学科申请尚未通过审核");
        }
        if (task.getRequestedCategoryName() != null)
            task.setCategoryId(catalog.category(task.getSubjectId(), task.getRequestedCategoryName()));
        if (task.getCategoryId() != null) {
            var category = categories.findById(task.getCategoryId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_ERROR, "资料分类不存在"));
            if (category.getSubjectId() != null && !task.getSubjectId().equals(category.getSubjectId()))
                throw new BusinessException(ErrorCode.PARAM_ERROR, "分类不属于所选学科");
        }
    }
}
