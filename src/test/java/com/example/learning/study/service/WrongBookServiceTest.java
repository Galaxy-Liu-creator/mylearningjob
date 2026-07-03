package com.example.learning.study.service;

import com.example.learning.study.repository.WrongQuestionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * WrongBookService 判分结果同步逻辑的单元测试（不涉及 Redis Stream 消费者）。
 */
@ExtendWith(MockitoExtension.class)
class WrongBookServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long QUESTION_ID = 100L;

    @Mock
    private WrongQuestionRepository wrongQuestionRepository;

    private WrongBookService wrongBookService;

    @BeforeEach
    void setUp() {
        wrongBookService = new WrongBookService(wrongQuestionRepository);
    }

    @Test
    void applyGradedAnswer_wrong_upsertsWrongCount() {
        wrongBookService.applyGradedAnswer(USER_ID, QUESTION_ID, false);

        verify(wrongQuestionRepository)
                .upsertWrongCount(eq(USER_ID), eq(QUESTION_ID), any(LocalDateTime.class));
        verify(wrongQuestionRepository, never()).markResolved(anyLong(), anyLong());
    }

    @Test
    void applyGradedAnswer_correct_marksResolved() {
        wrongBookService.applyGradedAnswer(USER_ID, QUESTION_ID, true);

        verify(wrongQuestionRepository).markResolved(USER_ID, QUESTION_ID);
        verify(wrongQuestionRepository, never())
                .upsertWrongCount(anyLong(), anyLong(), any(LocalDateTime.class));
    }
}
