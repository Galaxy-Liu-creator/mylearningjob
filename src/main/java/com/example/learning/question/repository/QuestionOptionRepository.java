package com.example.learning.question.repository;

import com.example.learning.question.entity.QuestionOption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;

import java.util.Collection;
import java.util.List;

public interface QuestionOptionRepository extends JpaRepository<QuestionOption, Long> {

    List<QuestionOption> findByQuestionIdOrderByLabelAsc(Long questionId);

    /** 批量查选项（避免 N+1），调用方按 questionId 分组组装 */
    List<QuestionOption> findByQuestionIdInOrderByLabelAsc(Collection<Long> questionIds);

    @Modifying
    void deleteByQuestionId(Long questionId);
}
