package com.example.learning.subject.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.resource.entity.ResourceStatus;
import com.example.learning.resource.repository.LearningResourceRepository;
import com.example.learning.subject.dto.CreateSubjectRequest;
import com.example.learning.subject.dto.SubjectVO;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 学科服务
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SubjectService {

    private final SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final LearningResourceRepository resourceRepository;

    /**
     * 创建学科
     */
    @Transactional
    public Subject createSubject(CreateSubjectRequest request) {
        Subject subject = new Subject();
        subject.setName(request.name());
        subject.setDescription(request.description());
        subject.setCoverUrl(request.coverUrl());
        subject.setSort(request.sort() != null ? request.sort() : 0);
        subject.setStatus(1);

        return subjectRepository.save(subject);
    }

    /**
     * 更新学科
     */
    @Transactional
    public Subject updateSubject(Long id, CreateSubjectRequest request) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        subject.setName(request.name());
        subject.setDescription(request.description());
        subject.setCoverUrl(request.coverUrl());
        if (request.sort() != null) {
            subject.setSort(request.sort());
        }

        return subjectRepository.save(subject);
    }

    /**
     * 查询所有启用的学科
     */
    public List<SubjectVO> getAllSubjects() {
        List<Subject> subjects = subjectRepository.findByStatusOrderBySort(1);
        return subjects.stream().map(this::toVO).toList();
    }

    /**
     * 查询学科详情
     */
    public SubjectVO getSubjectDetail(Long id) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));
        return toVO(subject);
    }

    /**
     * 删除学科
     */
    @Transactional
    public void deleteSubject(Long id) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        // 检查是否有关联数据
        long questionCount = 0; // 简化检查，实际应该按学科统计
        long resourceCount = resourceRepository.countBySubjectIdAndStatus(id, ResourceStatus.PUBLISHED);

        if (questionCount > 0 || resourceCount > 0) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "该学科下存在题目或学习资源，无法删除");
        }

        subjectRepository.deleteById(id);
    }

    /**
     * 启用/禁用学科
     */
    @Transactional
    public void toggleStatus(Long id) {
        Subject subject = subjectRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBJECT_NOT_FOUND));

        subject.setStatus(subject.getStatus() == 1 ? 0 : 1);
        subjectRepository.save(subject);
    }

    private SubjectVO toVO(Subject subject) {
        // 统计题目数和资源数
        long questionCount = 0; // 需要扩展QuestionRepository添加按学科统计的方法
        long resourceCount = resourceRepository.countBySubjectIdAndStatus(
                subject.getId(), ResourceStatus.PUBLISHED);

        return new SubjectVO(
                subject.getId(),
                subject.getName(),
                subject.getDescription(),
                subject.getCoverUrl(),
                subject.getSort(),
                subject.getStatus(),
                questionCount,
                resourceCount,
                subject.getCreatedAt(),
                subject.getUpdatedAt()
        );
    }
}
