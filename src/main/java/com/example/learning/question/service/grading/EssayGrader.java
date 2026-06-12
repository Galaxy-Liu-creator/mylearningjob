package com.example.learning.question.service.grading;

import com.example.learning.question.entity.QuestionType;
import org.springframework.stereotype.Component;

/**
 * 大题：不自动判分，返回 null 表示待自评。
 */
@Component
public class EssayGrader implements AnswerGrader {

    @Override
    public QuestionType supportedType() {
        return QuestionType.ESSAY;
    }

    @Override
    public Boolean grade(String correctAnswer, String userAnswer) {
        return null;
    }
}
