package com.example.learning.question.service.grading;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.question.entity.QuestionType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 判分策略单测：覆盖四种题型判分规则与未知题型分发异常。
 */
class GradingServiceTest {

    private final GradingService service = new GradingService(List.of(
            new SingleChoiceGrader(), new MultipleChoiceGrader(),
            new JudgeGrader(), new EssayGrader()));

    // ---- 单选 ----

    @Test
    void single_exactMatch_correct() {
        assertTrue(service.grade(QuestionType.SINGLE, "A", "A"));
    }

    @Test
    void single_trimAndCaseInsensitive_correct() {
        assertTrue(service.grade(QuestionType.SINGLE, "A", " a "));
    }

    @Test
    void single_wrongOption_incorrect() {
        assertFalse(service.grade(QuestionType.SINGLE, "A", "B"));
    }

    @Test
    void single_nullUserAnswer_incorrect() {
        assertFalse(service.grade(QuestionType.SINGLE, "A", null));
    }

    // ---- 多选 ----

    @Test
    void multiple_orderInsensitive_correct() {
        assertTrue(service.grade(QuestionType.MULTIPLE, "A,C", "C,A"));
    }

    @Test
    void multiple_whitespaceAndCaseAndDuplicate_normalized_correct() {
        assertTrue(service.grade(QuestionType.MULTIPLE, "A,C", " c , a , A "));
    }

    @Test
    void multiple_missingOption_incorrect() {
        assertFalse(service.grade(QuestionType.MULTIPLE, "A,B,C", "A,B"));
    }

    @Test
    void multiple_extraOption_incorrect() {
        assertFalse(service.grade(QuestionType.MULTIPLE, "A,C", "A,B,C"));
    }

    @Test
    void multiple_nullCorrectAnswer_incorrect() {
        assertFalse(service.grade(QuestionType.MULTIPLE, null, "A"));
    }

    // ---- 判断 ----

    @Test
    void judge_caseInsensitive_correct() {
        assertTrue(service.grade(QuestionType.JUDGE, "T", "t"));
    }

    @Test
    void judge_wrong_incorrect() {
        assertFalse(service.grade(QuestionType.JUDGE, "T", "F"));
    }

    // ---- 大题 ----

    @Test
    void essay_returnsNull_pendingSelfGrade() {
        assertNull(service.grade(QuestionType.ESSAY, "参考答案", "学生作答"));
    }

    // ---- 分发 ----

    @Test
    void unsupportedType_throwsBusinessException() {
        GradingService empty = new GradingService(List.of());
        assertThrows(BusinessException.class,
                () -> empty.grade(QuestionType.SINGLE, "A", "A"));
    }
}
