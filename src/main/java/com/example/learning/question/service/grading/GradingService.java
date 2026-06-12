package com.example.learning.question.service.grading;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.entity.QuestionType;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 判分分发：注入全部 AnswerGrader 构造 EnumMap，按题型分发（策略模式）。
 */
@Service
public class GradingService {

    private final Map<QuestionType, AnswerGrader> graders;

    public GradingService(List<AnswerGrader> graderList) {
        this.graders = new EnumMap<>(QuestionType.class);
        for (AnswerGrader grader : graderList) {
            this.graders.put(grader.supportedType(), grader);
        }
    }

    public Boolean grade(QuestionType type, String correctAnswer, String userAnswer) {
        AnswerGrader grader = graders.get(type);
        if (grader == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "暂不支持的题型: " + type);
        }
        return grader.grade(correctAnswer, userAnswer);
    }
}
