package com.example.learning.question.service.grading;

import com.example.learning.question.entity.QuestionType;

/**
 * 判分策略接口：新增题型只需新增实现类，零修改分发逻辑。
 */
public interface AnswerGrader {

    QuestionType supportedType();

    /**
     * @return true 对 / false 错 / null 待自评（大题）
     */
    Boolean grade(String correctAnswer, String userAnswer);
}
