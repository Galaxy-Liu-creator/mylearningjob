package com.example.learning.question.service.grading;

import com.example.learning.question.entity.QuestionType;
import org.springframework.stereotype.Component;

/**
 * 判断：T / F 精确比较。
 */
@Component
public class JudgeGrader implements AnswerGrader {

    @Override
    public QuestionType supportedType() {
        return QuestionType.JUDGE;
    }

    @Override
    public Boolean grade(String correctAnswer, String userAnswer) {
        if (correctAnswer == null || userAnswer == null) {
            return Boolean.FALSE;
        }
        return correctAnswer.trim().equalsIgnoreCase(userAnswer.trim());
    }
}
