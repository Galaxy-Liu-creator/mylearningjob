package com.example.learning.question.service.grading;

import com.example.learning.question.entity.QuestionType;
import org.springframework.stereotype.Component;

/**
 * 单选：精确比较。
 */
@Component
public class SingleChoiceGrader implements AnswerGrader {

    @Override
    public QuestionType supportedType() {
        return QuestionType.SINGLE;
    }

    @Override
    public Boolean grade(String correctAnswer, String userAnswer) {
        if (correctAnswer == null || userAnswer == null) {
            return Boolean.FALSE;
        }
        return correctAnswer.trim().equalsIgnoreCase(userAnswer.trim());
    }
}
