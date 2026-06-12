package com.example.learning.question.service.grading;

import com.example.learning.question.entity.QuestionType;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * 多选：双方按字母排序后比较（"A,C" == "C,A"）。
 */
@Component
public class MultipleChoiceGrader implements AnswerGrader {

    @Override
    public QuestionType supportedType() {
        return QuestionType.MULTIPLE;
    }

    @Override
    public Boolean grade(String correctAnswer, String userAnswer) {
        if (correctAnswer == null || userAnswer == null) {
            return Boolean.FALSE;
        }
        return normalize(correctAnswer).equals(normalize(userAnswer));
    }

    private String normalize(String answer) {
        return Arrays.stream(answer.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toUpperCase)
                .distinct()
                .sorted()
                .collect(Collectors.joining(","));
    }
}
