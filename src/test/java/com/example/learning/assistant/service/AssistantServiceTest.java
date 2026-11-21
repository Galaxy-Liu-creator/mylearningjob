package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.dto.AiProtocol;
import com.example.learning.ai.dto.ChatCompletionRequest;
import com.example.learning.ai.dto.ReasoningEffort;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.assistant.dto.QaHistoryItemVO;
import com.example.learning.assistant.dto.QaSessionVO;
import com.example.learning.assistant.entity.RagQaLog;
import com.example.learning.assistant.entity.RagQaSession;
import com.example.learning.assistant.repository.RagQaLogRepository;
import com.example.learning.assistant.repository.RagQaSessionRepository;
import com.example.learning.assistant.retrieve.Retriever;
import com.example.learning.assistant.retrieve.Snippet;
import com.example.learning.assistant.service.AssistantAttachmentService.AttachmentContext;
import com.example.learning.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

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
    private static final Long SESSION_ID = 99L;

    @Mock
    private AiClient aiClient;

    @Mock
    private UserAiConfigService userAiConfigService;

    @Mock
    private Retriever retriever;

    @Mock
    private RagQaLogRepository qaLogRepository;

    @Mock
    private RagQaSessionRepository sessionRepository;

    @Mock
    private AssistantAttachmentService attachmentService;

    private AssistantService service;
    private AiCallTarget defaultTarget;

    @BeforeEach
    void setUp() {
        defaultTarget = new AiCallTarget(AiProtocol.OPENAI, "https://api.example.com/v1",
                "user-key", "deepseek-chat", ReasoningEffort.HIGH, "DeepSeek");
        lenient().when(userAiConfigService.requireActiveTarget(any(), any(), any(), any()))
                .thenReturn(defaultTarget);
        service = new AssistantService(aiClient, userAiConfigService, retriever, qaLogRepository, sessionRepository,
                attachmentService, new ObjectMapper());
        // 默认无附件（各用例按需覆盖）
        lenient().when(attachmentService.buildContext(any(), any()))
                .thenReturn(new AttachmentContext("", List.of()));
        // 默认：新建会话时补 id（模拟数据库自增）
        lenient().when(sessionRepository.save(any(RagQaSession.class))).thenAnswer(inv -> {
            RagQaSession s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(SESSION_ID);
            }
            return s;
        });
    }

    private Snippet snippet(String title, String text) {
        return new Snippet("BLOCK", 1L, 2L, title, text, 8.5);
    }

    private RagQaSession ownedSession() {
        RagQaSession s = new RagQaSession();
        s.setId(SESSION_ID);
        s.setUserId(USER_ID);
        s.setSubjectId(SUBJECT_ID);
        s.setTitle("已有会话");
        return s;
    }

    private AskRequest askRequest(String question) {
        return new AskRequest(question, null, null, null);
    }

    private List<ServerSentEvent<String>> ask(AskRequest request) {
        return service.ask(USER_ID, SUBJECT_ID, request).collectList().block();
    }

    @Test
    void noHit_answersFromGeneralKnowledge_withDisclaimer_andNoSources() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("分层 模型");
        when(retriever.retrieve(SUBJECT_ID, "分层 模型", AssistantService.TOP_K)).thenReturn(List.of());
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(Flux.just("说明：本学科资料中暂无直接相关内容。", "分层模型是……"));

        List<ServerSentEvent<String>> events = ask(askRequest("什么是分层模型？"));

        // 零命中：session 之后不发 sources，直接流式生成 + done
        assertEquals(4, events.size());
        assertEquals("session", events.get(0).event());
        assertEquals("delta", events.get(1).event());
        assertEquals("done", events.get(3).event());

        // 系统提示词切换到「未引用学科资料」模式
        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStream(same(defaultTarget), systemPrompt.capture(), anyList(), anyString());
        assertTrue(systemPrompt.getValue().contains("未引用本学科资料"));
        verify(qaLogRepository).save(any(RagQaLog.class));
    }

    @Test
    void unconfiguredUser_failsWithoutCreatingSessionOrCallingAi() {
        when(userAiConfigService.requireActiveTarget(eq(USER_ID), any(), any(), any()))
                .thenThrow(new BusinessException(ErrorCode.DATA_NOT_READY, "请先配置个人 API 密钥"));

        List<ServerSentEvent<String>> events = ask(askRequest("未配置时提问"));

        assertEquals(1, events.size());
        assertEquals("error", events.get(0).event());
        assertTrue(events.get(0).data().contains("个人 API"));
        verifyNoInteractions(aiClient);
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void hit_systemPromptDemandsGroundedAnswer() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段", "内容")));
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("答"));

        ask(askRequest("问题"));

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStream(same(defaultTarget), systemPrompt.capture(), anyList(), anyString());
        assertTrue(systemPrompt.getValue().contains("贴合资料内容"));
    }

    @Test
    void hit_emitsSessionSourcesDeltasDone_andLogsWithSessionId() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("传输层 作用");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("OSI 模型", "传输层负责端到端可靠传输")));
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(Flux.just("传输层负责", "端到端传输 [1]"));

        List<ServerSentEvent<String>> events = ask(askRequest("传输层是干什么的？"));

        assertEquals(5, events.size());
        assertEquals("session", events.get(0).event());
        assertTrue(events.get(0).data().contains("\"id\":" + SESSION_ID));
        assertEquals("sources", events.get(1).event());
        assertTrue(events.get(1).data().contains("OSI 模型"));
        assertEquals("delta", events.get(2).event());
        assertEquals("done", events.get(4).event());

        ArgumentCaptor<RagQaLog> captor = ArgumentCaptor.forClass(RagQaLog.class);
        verify(qaLogRepository).save(captor.capture());
        assertEquals("传输层负责端到端传输 [1]", captor.getValue().getAnswer());
        assertEquals(USER_ID, captor.getValue().getUserId());
        assertEquals(SESSION_ID, captor.getValue().getSessionId());
        // 落库后仅刷新活跃时间（不整实体回存，防覆盖流式期间的重命名）
        verify(sessionRepository).touch(eq(SESSION_ID), any(LocalDateTime.class));
    }

    @Test
    void ask_withoutSessionId_createsSessionTitledByQuestionPrefix() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("答"));

        ask(askRequest("这是一个特别特别特别特别长的问题标题需要被截断的情况"));

        ArgumentCaptor<RagQaSession> captor = ArgumentCaptor.forClass(RagQaSession.class);
        // 建会话 save 一次；落库后仅 touch 刷新活跃时间，不再整实体回存
        verify(sessionRepository).save(captor.capture());
        RagQaSession created = captor.getValue();
        assertEquals(USER_ID, created.getUserId());
        assertEquals(SUBJECT_ID, created.getSubjectId());
        assertEquals(AssistantService.TITLE_MAX_LEN, created.getTitle().length());
    }

    @Test
    void ask_titleTruncationKeepsSurrogatePairsIntact() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("答"));

        // 25 个 emoji（每个占 2 个 char 的代理对），标题按码点截断不得劈开
        ask(askRequest("😀".repeat(25)));

        ArgumentCaptor<RagQaSession> captor = ArgumentCaptor.forClass(RagQaSession.class);
        verify(sessionRepository).save(captor.capture());
        String title = captor.getValue().getTitle();
        assertEquals(AssistantService.TITLE_MAX_LEN, title.codePointCount(0, title.length()));
        assertFalse(Character.isHighSurrogate(title.charAt(title.length() - 1)));
    }

    @Test
    void ask_withOwnedSessionId_reusesSession() {
        RagQaSession existing = ownedSession();
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(existing));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("答"));

        List<ServerSentEvent<String>> events =
                ask(new AskRequest("继续问", SESSION_ID, null, null));

        assertEquals("session", events.get(0).event());
        assertTrue(events.get(0).data().contains("已有会话"));

        ArgumentCaptor<RagQaLog> captor = ArgumentCaptor.forClass(RagQaLog.class);
        verify(qaLogRepository).save(captor.capture());
        assertEquals(SESSION_ID, captor.getValue().getSessionId());
    }

    @Test
    void ask_withForeignSessionId_fallsBackToNewSession() {
        RagQaSession foreign = ownedSession();
        foreign.setUserId(777L);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(foreign));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("答"));

        ask(new AskRequest("问题", SESSION_ID, null, null));

        // 他人会话不可续聊：为当前用户新建会话
        ArgumentCaptor<RagQaSession> captor = ArgumentCaptor.forClass(RagQaSession.class);
        verify(sessionRepository, atLeastOnce()).save(captor.capture());
        assertEquals(USER_ID, captor.getAllValues().get(0).getUserId());
    }

    @Test
    void rewriteFailure_fallsBackToOriginalQuestion() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString()))
                .thenThrow(new RuntimeException("限流"));
        when(retriever.retrieve(eq(SUBJECT_ID), eq("传输层是干什么的？"), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("答"));

        ask(askRequest("传输层是干什么的？"));

        // 改写失败 → 用原句检索
        verify(retriever).retrieve(SUBJECT_ID, "传输层是干什么的？", AssistantService.TOP_K);
    }

    @Test
    void prompt_containsNumberedSnippetsAndHistory() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段一", "内容一"), snippet("片段二", "内容二")));
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("答"));

        ask(new AskRequest("新问题", null, List.of(new AskRequest.HistoryItem("旧问题", "旧回答")), null));

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStream(same(defaultTarget), anyString(), anyList(), userPrompt.capture());
        String prompt = userPrompt.getValue();
        assertTrue(prompt.contains("[1] 内容一"));
        assertTrue(prompt.contains("[2] 内容二"));
        assertTrue(prompt.contains("旧问题"));
        assertTrue(prompt.contains("新问题"));
    }

    @Test
    void streamError_emitsErrorEvent() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段", "内容")));
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(Flux.error(new RuntimeException("网关超时")));

        List<ServerSentEvent<String>> events = ask(askRequest("问题"));

        assertEquals("session", events.get(0).event());
        assertEquals("sources", events.get(1).event());
        assertEquals("error", events.get(events.size() - 1).event());
        assertTrue(events.get(events.size() - 1).data().contains("网关超时"));
        // 首问即失败：本次新建且无消息的空会话应被异步回收
        verify(sessionRepository, timeout(2000)).deleteById(SESSION_ID);
    }

    @Test
    void streamError_onExistingSession_doesNotDeleteSession() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(ownedSession()));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(Flux.error(new RuntimeException("网关超时")));

        List<ServerSentEvent<String>> events = ask(new AskRequest("继续问", SESSION_ID, null, null));

        // 续聊失败只报错，不回收既有会话
        assertEquals("error", events.get(events.size() - 1).event());
        verify(sessionRepository, never()).deleteById(any());
    }

    @Test
    void attachmentsOnly_zeroHit_stillAnswersFromAttachment_withoutSources() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(attachmentService.buildContext(any(), any())).thenReturn(new AttachmentContext(
                "附件[1]（文件名：Main.java）内容：\npublic class Main {}\n\n", List.of()));
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("这段代码定义了 Main 类"));

        List<ServerSentEvent<String>> events = ask(new AskRequest("这个文件写了什么？", null, null,
                List.of(new AskRequest.AttachmentRef("/upload/2026/07/08/a.java", "Main.java"))));

        // 无命中但有附件：session 后不发 sources、不走固定答复，直接生成
        assertEquals("session", events.get(0).event());
        assertEquals("delta", events.get(1).event());
        assertEquals("done", events.get(events.size() - 1).event());

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStream(same(defaultTarget), anyString(), anyList(), userPrompt.capture());
        assertTrue(userPrompt.getValue().contains("public class Main"));
        assertTrue(userPrompt.getValue().contains("这个文件写了什么？"));
    }

    @Test
    void imageAttachment_callsLlmWithMultimodalImagesAndPrompt() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段", "内容")));
        Object imageBlock = ChatCompletionRequest.ImageBlock.base64("image/png", "aGk=");
        when(attachmentService.buildContext(any(), any())).thenReturn(new AttachmentContext(
                "附件[1]（文件名：题目.png）为图片，已作为图像输入提供。\n\n", List.of(imageBlock)));
        when(aiClient.chatCompletionStream(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(Flux.just("图中"));

        List<ServerSentEvent<String>> events = ask(new AskRequest("图里的题怎么解？", null, null,
                List.of(new AskRequest.AttachmentRef("/upload/2026/07/08/b.png", "题目.png"))));

        assertEquals("done", events.get(events.size() - 1).event());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AiClient.ImageInput>> imagesCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStream(same(defaultTarget), anyString(), imagesCaptor.capture(), promptCaptor.capture());
        assertEquals(1, imagesCaptor.getValue().size());
        assertEquals("image/png", imagesCaptor.getValue().get(0).mediaType());
        assertEquals("aGk=", imagesCaptor.getValue().get(0).base64());
        assertTrue(promptCaptor.getValue().contains("图里的题怎么解？"));
    }

    // ---- 会话管理 ----

    @Test
    void sessions_mapsToVO_orderedByRepository() {
        RagQaSession s = ownedSession();
        s.setCreatedAt(LocalDateTime.of(2026, 7, 1, 10, 0));
        s.setUpdatedAt(LocalDateTime.of(2026, 7, 8, 9, 30));
        when(sessionRepository.findByUserIdAndSubjectIdOrderByUpdatedAtDesc(
                eq(USER_ID), eq(SUBJECT_ID), any(Pageable.class)))
                .thenReturn(List.of(s));

        List<QaSessionVO> sessions = service.sessions(USER_ID, SUBJECT_ID);

        assertEquals(1, sessions.size());
        assertEquals(SESSION_ID, sessions.get(0).id());
        assertEquals("已有会话", sessions.get(0).title());
        assertEquals(LocalDateTime.of(2026, 7, 8, 9, 30), sessions.get(0).updatedAt());
    }

    @Test
    void sessionMessages_mapsLogsParsesSources_andRestoresChronologicalOrder() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(ownedSession()));
        RagQaLog older = new RagQaLog();
        older.setId(1L);
        older.setQuestion("什么是传输层？");
        older.setAnswer("传输层负责端到端传输 [1]");
        older.setHitSnippetsJson(
                "[{\"sourceType\":\"BLOCK\",\"sourceId\":1,\"resourceId\":2,\"title\":\"OSI\",\"text\":\"内容\",\"score\":8.5}]");
        RagQaLog newer = new RagQaLog();
        newer.setId(2L);
        newer.setQuestion("追问");
        newer.setAnswer("追答");
        // 仓库按 id 倒序取最近 N 条，服务端应反转回时间正序
        when(qaLogRepository.findBySessionIdOrderByIdDesc(eq(SESSION_ID), any(Pageable.class)))
                .thenReturn(List.of(newer, older));

        List<QaHistoryItemVO> items = service.sessionMessages(USER_ID, SUBJECT_ID, SESSION_ID);

        assertEquals(2, items.size());
        assertEquals("什么是传输层？", items.get(0).question());
        assertEquals("追问", items.get(1).question());
        assertEquals(1, items.get(0).sources().size());
        assertEquals("OSI", items.get(0).sources().get(0).title());
    }

    @Test
    void sessionMessages_badSnippetJson_degradesToEmptySources() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(ownedSession()));
        RagQaLog qaLog = new RagQaLog();
        qaLog.setQuestion("旧问题");
        qaLog.setAnswer("旧回答");
        qaLog.setHitSnippetsJson("坏掉的json{{{");
        when(qaLogRepository.findBySessionIdOrderByIdDesc(eq(SESSION_ID), any(Pageable.class)))
                .thenReturn(List.of(qaLog));

        List<QaHistoryItemVO> items = service.sessionMessages(USER_ID, SUBJECT_ID, SESSION_ID);

        assertEquals(1, items.size());
        assertTrue(items.get(0).sources().isEmpty());
    }

    @Test
    void sessionMessages_foreignSession_throwsNotFound() {
        RagQaSession foreign = ownedSession();
        foreign.setUserId(777L);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(foreign));

        assertThrows(BusinessException.class,
                () -> service.sessionMessages(USER_ID, SUBJECT_ID, SESSION_ID));
    }

    @Test
    void sessionMessages_sessionOfOtherSubject_throwsNotFound() {
        RagQaSession otherSubject = ownedSession();
        otherSubject.setSubjectId(999L);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(otherSubject));

        // URL 学科层级与会话归属需一致
        assertThrows(BusinessException.class,
                () -> service.sessionMessages(USER_ID, SUBJECT_ID, SESSION_ID));
    }

    @Test
    void renameSession_stripsAndSaves() {
        RagQaSession session = ownedSession();
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));

        service.renameSession(USER_ID, SUBJECT_ID, SESSION_ID, "  期末复习  ");

        assertEquals("期末复习", session.getTitle());
        verify(sessionRepository).save(session);
    }

    @Test
    void deleteSession_removesMessagesAndSession() {
        RagQaSession session = ownedSession();
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));

        service.deleteSession(USER_ID, SUBJECT_ID, SESSION_ID);

        verify(qaLogRepository).deleteBySessionId(SESSION_ID);
        verify(sessionRepository).delete(session);
    }

    @Test
    void deleteSession_missing_throwsNotFound() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.empty());

        assertThrows(BusinessException.class,
                () -> service.deleteSession(USER_ID, SUBJECT_ID, SESSION_ID));
        verify(qaLogRepository, never()).deleteBySessionId(any());
    }
}
