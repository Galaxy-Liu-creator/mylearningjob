package com.example.learning.question.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionAiExplanation;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.QuestionAiExplanationRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * AI解析流式服务单元测试（Mock AiClient，不调真实API）。
 */
@ExtendWith(MockitoExtension.class)
class QuestionAiExplanationServiceTest {

    private static final Long QUESTION_ID = 1L;
    private static final String USER_ANSWER = "A";

    @Mock
    private QuestionAiExplanationRepository explanationRepository;

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private QuestionOptionRepository optionRepository;

    @Mock
    private AiClient aiClient;

    private QuestionAiExplanationService service;

    @BeforeEach
    void setUp() {
        AiProperties properties = new AiProperties();
        properties.setModel("gpt-5.5");
        // AiExtractionService 的两个提示词方法不依赖 AiClient，可传 null 构造
        service = new QuestionAiExplanationService(explanationRepository, questionRepository,
                optionRepository, new AiExtractionService(null), aiClient, properties);
    }

    private Question question() {
        Question question = new Question();
        question.setId(QUESTION_ID);
        question.setType(QuestionType.JUDGE);
        question.setContent("TCP 是无连接协议。");
        question.setAnswer("F");
        when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(question));
        return question;
    }

    private List<ServerSentEvent<String>> collect() {
        return service.streamExplanation(QUESTION_ID, USER_ANSWER).collectList().block();
    }

    @Test
    void questionNotFound_throws() {
        when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.streamExplanation(QUESTION_ID, USER_ANSWER));

        assertEquals(ErrorCode.QUESTION_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void markdownCacheHit_emitsCachedAndDone_withoutAiCall() {
        question();
        QuestionAiExplanation cached = new QuestionAiExplanation();
        cached.setExplanation("## 考查知识点\nTCP 面向连接");
        when(explanationRepository.findByQuestionIdAndUserAnswer(QUESTION_ID, USER_ANSWER))
                .thenReturn(Optional.of(cached));

        List<ServerSentEvent<String>> events = collect();

        assertEquals(2, events.size());
        assertEquals("cached", events.get(0).event());
        assertTrue(events.get(0).data().contains("考查知识点"));
        assertEquals("done", events.get(1).event());
        verify(aiClient, never()).chatCompletionStream(anyString(), anyString());
    }

    @Test
    void noCache_streamsDeltasAndSavesMarkdown() {
        question();
        when(explanationRepository.findByQuestionIdAndUserAnswer(QUESTION_ID, USER_ANSWER))
                .thenReturn(Optional.empty());
        when(aiClient.chatCompletionStream(anyString(), anyString()))
                .thenReturn(Flux.just("## 考查", "知识点\n", "TCP 面向连接"));

        List<ServerSentEvent<String>> events = collect();

        assertEquals(4, events.size());
        assertEquals("delta", events.get(0).event());
        assertEquals("done", events.get(3).event());

        ArgumentCaptor<QuestionAiExplanation> captor = ArgumentCaptor.forClass(QuestionAiExplanation.class);
        verify(explanationRepository).save(captor.capture());
        assertEquals("## 考查知识点\nTCP 面向连接", captor.getValue().getExplanation());
        assertEquals("gpt-5.5", captor.getValue().getModelName());
        assertEquals("F", captor.getValue().getCorrectAnswer());
    }

    @Test
    void legacyJsonCache_regeneratesAndOverwritesSameRow() {
        question();
        QuestionAiExplanation legacy = new QuestionAiExplanation();
        legacy.setExplanation("{\"knowledge_points\":[\"旧格式\"]}");
        when(explanationRepository.findByQuestionIdAndUserAnswer(QUESTION_ID, USER_ANSWER))
                .thenReturn(Optional.of(legacy));
        when(aiClient.chatCompletionStream(anyString(), anyString()))
                .thenReturn(Flux.just("## 新的 Markdown 解析"));

        List<ServerSentEvent<String>> events = collect();

        assertEquals("delta", events.get(0).event());
        verify(explanationRepository).save(same(legacy));
        assertEquals("## 新的 Markdown 解析", legacy.getExplanation());
    }

    @Test
    void aiError_emitsErrorEvent() {
        question();
        when(explanationRepository.findByQuestionIdAndUserAnswer(QUESTION_ID, USER_ANSWER))
                .thenReturn(Optional.empty());
        when(aiClient.chatCompletionStream(anyString(), anyString()))
                .thenReturn(Flux.error(new RuntimeException("中转站限流")));

        List<ServerSentEvent<String>> events = collect();

        assertEquals(1, events.size());
        assertEquals("error", events.get(0).event());
        assertTrue(events.get(0).data().contains("中转站限流"));
        verify(explanationRepository, never()).save(any());
    }

    @Test
    void emptyStream_doesNotCacheBlank() {
        question();
        when(explanationRepository.findByQuestionIdAndUserAnswer(QUESTION_ID, USER_ANSWER))
                .thenReturn(Optional.empty());
        when(aiClient.chatCompletionStream(anyString(), anyString())).thenReturn(Flux.empty());

        List<ServerSentEvent<String>> events = collect();

        assertEquals(1, events.size());
        assertEquals("done", events.get(0).event());
        verify(explanationRepository, never()).save(any());
    }
}
