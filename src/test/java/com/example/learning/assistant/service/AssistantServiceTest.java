package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.entity.RagQaLog;
import com.example.learning.assistant.repository.RagQaLogRepository;
import com.example.learning.assistant.retrieve.Retriever;
import com.example.learning.assistant.retrieve.Snippet;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * AI 助教（RAG 问答）服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AssistantServiceTest {

    private static final Long USER_ID = 10L;
    private static final Long SUBJECT_ID = 1L;

    @Mock
    private AiClient aiClient;

    @Mock
    private Retriever retriever;

    @Mock
    private RagQaLogRepository qaLogRepository;

    private AssistantService service;

    @BeforeEach
    void setUp() {
        service = new AssistantService(aiClient, retriever, qaLogRepository, new ObjectMapper());
    }

    private Snippet snippet(String title, String text) {
        return new Snippet("BLOCK", 1L, 2L, title, text, 8.5);
    }

    private List<ServerSentEvent<String>> ask(AskRequest request) {
        return service.ask(USER_ID, SUBJECT_ID, request).collectList().block();
    }

    @Test
    void noHit_shortCircuits_withoutLlmGeneration() {
        when(aiClient.chatCompletion(anyString(), anyString(), eq(false))).thenReturn("分层 模型");
        when(retriever.retrieve(SUBJECT_ID, "分层 模型", AssistantService.TOP_K)).thenReturn(List.of());

        List<ServerSentEvent<String>> events = ask(new AskRequest("什么是分层模型？", null));

        assertEquals(2, events.size());
        assertEquals("answer", events.get(0).event());
        assertEquals(AssistantService.NO_HIT_ANSWER, events.get(0).data());
        assertEquals("done", events.get(1).event());
        verify(aiClient, never()).chatCompletionStream(anyString(), anyString());
        verify(qaLogRepository).save(any(RagQaLog.class));
    }

    @Test
    void hit_emitsSourcesThenDeltasThenDone_andLogs() {
        when(aiClient.chatCompletion(anyString(), anyString(), eq(false))).thenReturn("传输层 作用");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("OSI 模型", "传输层负责端到端可靠传输")));
        when(aiClient.chatCompletionStream(anyString(), anyString()))
                .thenReturn(Flux.just("传输层负责", "端到端传输 [1]"));

        List<ServerSentEvent<String>> events = ask(new AskRequest("传输层是干什么的？", null));

        assertEquals(4, events.size());
        assertEquals("sources", events.get(0).event());
        assertTrue(events.get(0).data().contains("OSI 模型"));
        assertEquals("delta", events.get(1).event());
        assertEquals("done", events.get(3).event());

        ArgumentCaptor<RagQaLog> captor = ArgumentCaptor.forClass(RagQaLog.class);
        verify(qaLogRepository).save(captor.capture());
        assertEquals("传输层负责端到端传输 [1]", captor.getValue().getAnswer());
        assertEquals(USER_ID, captor.getValue().getUserId());
    }

    @Test
    void rewriteFailure_fallsBackToOriginalQuestion() {
        when(aiClient.chatCompletion(anyString(), anyString(), eq(false)))
                .thenThrow(new RuntimeException("限流"));
        when(retriever.retrieve(eq(SUBJECT_ID), eq("传输层是干什么的？"), anyInt())).thenReturn(List.of());

        ask(new AskRequest("传输层是干什么的？", null));

        // 改写失败 → 用原句检索
        verify(retriever).retrieve(SUBJECT_ID, "传输层是干什么的？", AssistantService.TOP_K);
    }

    @Test
    void prompt_containsNumberedSnippetsAndHistory() {
        when(aiClient.chatCompletion(anyString(), anyString(), eq(false))).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段一", "内容一"), snippet("片段二", "内容二")));
        when(aiClient.chatCompletionStream(anyString(), anyString())).thenReturn(Flux.just("答"));

        ask(new AskRequest("新问题", List.of(new AskRequest.HistoryItem("旧问题", "旧回答"))));

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStream(anyString(), userPrompt.capture());
        String prompt = userPrompt.getValue();
        assertTrue(prompt.contains("[1] 内容一"));
        assertTrue(prompt.contains("[2] 内容二"));
        assertTrue(prompt.contains("旧问题"));
        assertTrue(prompt.contains("新问题"));
    }

    @Test
    void streamError_emitsErrorEvent() {
        when(aiClient.chatCompletion(anyString(), anyString(), eq(false))).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段", "内容")));
        when(aiClient.chatCompletionStream(anyString(), anyString()))
                .thenReturn(Flux.error(new RuntimeException("网关超时")));

        List<ServerSentEvent<String>> events = ask(new AskRequest("问题", null));

        assertEquals("sources", events.get(0).event());
        assertEquals("error", events.get(events.size() - 1).event());
        assertTrue(events.get(events.size() - 1).data().contains("网关超时"));
    }
}
