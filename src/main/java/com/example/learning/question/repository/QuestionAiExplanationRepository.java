package com.example.learning.question.repository;

import com.example.learning.question.entity.QuestionAiExplanation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface QuestionAiExplanationRepository extends JpaRepository<QuestionAiExplanation, Long> {

    /**
     * 根据题目ID和用户答案查询缓存的解析
     */
    Optional<QuestionAiExplanation> findByQuestionIdAndUserAnswer(Long questionId, String userAnswer);

    /**
     * 根据题目ID查询解析（不考虑用户答案）
     */
    Optional<QuestionAiExplanation> findFirstByQuestionIdOrderByCreatedAtDesc(Long questionId);
}
