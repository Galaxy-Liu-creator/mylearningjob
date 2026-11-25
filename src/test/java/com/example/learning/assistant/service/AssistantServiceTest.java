package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.dto.AiProtocol;
import com.example.learning.ai.dto.ChatCompletionRequest;
import com.example.learning.ai.dto.ReasoningEffort;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AssistantReferenceOptionsVO;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.assistant.dto.QaHistoryItemVO;
import com.example.learning.assistant.dto.QaSessionVO;
import com.example.learning.assistant.entity.RagQaLog;
import com.example.learning.assistant.entity.RagQaSession;
import com.example.learning.assistant.repository.RagQaLogRepository;
import com.example.learning.assistant.repository.RagQaSessionRepository;
import com.example.learning.assistant.retrieve.RetrievalScope;
import com.example.learning.assistant.retrieve.Retriever;
import com.example.learning.assistant.retrieve.Snippet;
import com.example.learning.assistant.service.AssistantAttachmentService.AttachmentContext;
import com.example.learning.assistant.service.AssistantReferenceService.ResolvedReferences;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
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

    @Mock
    private AssistantReferenceService referenceService;

    @Mock
    private SubjectRepository subjectRepository;

    private AssistantService service;
    private AiCallTarget defaultTarget;

    @BeforeEach
    void setUp() {
        defaultTarget = new AiCallTarget(AiProtocol.OPENAI, "https://api.example.com/v1",
                "user-key", "deepseek-chat", ReasoningEffort.HIGH, "DeepSeek");
        lenient().when(userAiConfigService.requireActiveTarget(any(), any(), any(), any()))
                .thenReturn(defaultTarget);
        Subject enabledSubject = new Subject();
        enabledSubject.setId(SUBJECT_ID);
        enabledSubject.setName("计算机网络");
        enabledSubject.setStatus(1);
        lenient().when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(enabledSubject));
        service = new AssistantService(aiClient, userAiConfigService, retriever, qaLogRepository, sessionRepository,
                attachmentService, referenceService, subjectRepository, new ObjectMapper());
        // 默认无附件、无显式 @ 引用（各用例按需覆盖）
        lenient().when(attachmentService.buildContext(any(), any(), any()))
                .thenReturn(new AttachmentContext("", List.of()));
        lenient().when(referenceService.resolve(any(), any(), any()))
                .thenReturn(ResolvedReferences.all());
        // 默认无持久化历史
        lenient().when(qaLogRepository.findBySessionIdOrderByIdDesc(any(), any(Pageable.class)))
                .thenReturn(List.of());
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

    private static Flux<AiClient.StreamChunk> contentFlux(String... parts) {
        return Flux.fromArray(parts).map(AiClient.StreamChunk::content);
    }

    private static List<ServerSentEvent<String>> coreEvents(List<ServerSentEvent<String>> events) {
        return events.stream()
                .filter(e -> !"stage".equals(e.event()) && !"reasoning".equals(e.event()))
                .toList();
    }

    @Test
    void noHit_answersFromGeneralKnowledge_withDisclaimer_andNoSources() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("分层 模型");
        when(retriever.retrieve(SUBJECT_ID, "分层 模型", AssistantService.TOP_K)).thenReturn(List.of());
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(contentFlux("说明：本学科资料中暂无直接相关内容。", "分层模型是……"));

        List<ServerSentEvent<String>> events = ask(askRequest("什么是分层模型？"));
        List<ServerSentEvent<String>> core = coreEvents(events);

        // 零命中：核心事件序列为 session → delta*2 → done（不含 sources），且包含阶段进度事件
        assertEquals(List.of("session", "delta", "delta", "done"),
                core.stream().map(ServerSentEvent::event).toList());
        assertTrue(events.stream().anyMatch(e -> "stage".equals(e.event()) && e.data().contains("未命中直接相关资料")));

        // 系统提示词切换到「未引用学科资料」模式
        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(same(defaultTarget), systemPrompt.capture(), anyList(), anyString());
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
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("答"));

        ask(askRequest("问题"));

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(same(defaultTarget), systemPrompt.capture(), anyList(), anyString());
        assertTrue(systemPrompt.getValue().contains("贴合资料内容"));
    }

    @Test
    void hit_emitsSessionSourcesDeltasDone_andLogsWithSessionId() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("传输层 作用");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("OSI 模型", "传输层负责端到端可靠传输")));
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(contentFlux("传输层负责", "端到端传输 [1]"));

        List<ServerSentEvent<String>> events = ask(askRequest("传输层是干什么的？"));
        List<ServerSentEvent<String>> core = coreEvents(events);

        assertEquals(List.of("session", "sources", "delta", "delta", "done"),
                core.stream().map(ServerSentEvent::event).toList());
        assertTrue(core.get(0).data().contains("\"id\":" + SESSION_ID));
        assertTrue(core.get(1).data().contains("OSI 模型"));

        ArgumentCaptor<RagQaLog> captor = ArgumentCaptor.forClass(RagQaLog.class);
        verify(qaLogRepository).save(captor.capture());
        assertEquals("传输层负责端到端传输 [1]", captor.getValue().getAnswer());
        assertEquals(USER_ID, captor.getValue().getUserId());
        assertEquals(SESSION_ID, captor.getValue().getSessionId());
        // 落库后仅刷新活跃时间（不整实体回存，防覆盖流式期间的重命名）
        verify(sessionRepository).touch(eq(SESSION_ID), any(LocalDateTime.class));
    }

    @Test
    void ask_withoutSessionId_generatesConciseTitleViaAi_andCleansFormatting() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), argThat(s -> s.contains("对话标题生成器")), anyString()))
                .thenReturn("<think>分析核心问题</think>\n「操作系统核心概念梳理」。");
        when(aiClient.chatCompletion(any(AiCallTarget.class), argThat(s -> s.contains("检索查询改写器")), anyString()))
                .thenReturn("操作系统 用户态 并发");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(contentFlux("答"));

        List<ServerSentEvent<String>> events = ask(askRequest("你根据当前已有的六篇讲义回答我下面的问题：操作系统的功能、用户态和内核态、并发"));

        ArgumentCaptor<RagQaSession> captor = ArgumentCaptor.forClass(RagQaSession.class);
        // 建会话 save 一次；落库后仅 touch 刷新活跃时间，不再整实体回存
        verify(sessionRepository).save(captor.capture());
        RagQaSession created = captor.getValue();
        assertEquals(USER_ID, created.getUserId());
        assertEquals(SUBJECT_ID, created.getSubjectId());
        assertEquals("操作系统核心概念梳理", created.getTitle());
        assertTrue(events.stream().anyMatch(e -> "session".equals(e.event()) && e.data().contains("操作系统核心概念梳理")));
    }

    @Test
    void ask_titleFallback_truncatesLongPrefixAndKeepsSurrogatePairsIntact() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), argThat(s -> s.contains("对话标题生成器")), anyString()))
                .thenThrow(new RuntimeException("title llm unavailable"));
        when(aiClient.chatCompletion(any(AiCallTarget.class), argThat(s -> s.contains("检索查询改写器")), anyString()))
                .thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(contentFlux("答"));

        // 25 个 emoji（每个占 2 个 char 的代理对），AI 命名异常时回退首问按码点截断不得劈开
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
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("答"));

        List<ServerSentEvent<String>> events =
                ask(new AskRequest("继续问", SESSION_ID, null, null));

        List<ServerSentEvent<String>> core = coreEvents(events);
        assertEquals("session", core.get(0).event());
        assertTrue(core.get(0).data().contains("已有会话"));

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
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("答"));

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
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("答"));

        ask(askRequest("传输层是干什么的？"));

        // 改写失败 → 用原句检索
        verify(retriever).retrieve(SUBJECT_ID, "传输层是干什么的？", AssistantService.TOP_K);
    }

    @Test
    void prompt_containsNumberedSnippetsAndServerSideHistoryOnExistingSession() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(ownedSession()));
        RagQaLog older = new RagQaLog();
        older.setQuestion("第一轮旧问题");
        older.setAnswer("第一轮旧回答");
        RagQaLog newer = new RagQaLog();
        newer.setQuestion("第二轮旧问题");
        newer.setAnswer("第二轮旧回答");
        when(qaLogRepository.findBySessionIdOrderByIdDesc(eq(SESSION_ID), any(Pageable.class)))
                .thenReturn(List.of(newer, older));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段一", "内容一"), snippet("片段二", "内容二")));
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("答"));

        // 即使客户端传了伪造的 history，也必须以服务端当前会话的持久化日志为准
        ask(new AskRequest("新问题", SESSION_ID,
                List.of(new AskRequest.HistoryItem("伪造历史问题", "伪造历史回答")), null));

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(same(defaultTarget), anyString(), anyList(), userPrompt.capture());
        String prompt = userPrompt.getValue();
        assertTrue(prompt.contains("[1] 内容一"));
        assertTrue(prompt.contains("[2] 内容二"));
        assertTrue(prompt.contains("第一轮旧问题"));
        assertTrue(prompt.contains("第二轮旧问题"));
        assertTrue(prompt.indexOf("第一轮旧问题") < prompt.indexOf("第二轮旧问题"), "历史问答须保持时间正序");
        assertFalse(prompt.contains("伪造历史问题"), "必须忽略前端透传的 history");
        assertTrue(prompt.contains("新问题"));
    }

    @Test
    void newSession_ignoresClientSuppliedHistory_andInjectsSubjectName() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("传输层");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("答"));

        ask(new AskRequest("什么是拥塞控制？", null,
                List.of(new AskRequest.HistoryItem("高等数学求导", "跨学科历史")), null));

        ArgumentCaptor<String> rewriteSystem = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletion(any(AiCallTarget.class), rewriteSystem.capture(), eq("什么是拥塞控制？"));
        assertTrue(rewriteSystem.getValue().contains("计算机网络"), "查询改写提示词须注入学科名称");

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(same(defaultTarget), systemPrompt.capture(), anyList(), userPrompt.capture());
        assertTrue(systemPrompt.getValue().contains("计算机网络"), "系统提示词须声明当前学科身份");
        assertFalse(userPrompt.getValue().contains("高等数学求导"), "新建会话不得采信客户端透传 history");
    }

    @Test
    void ask_crossSubjectSessionId_startsFreshSessionWithoutHistoryLeak() {
        RagQaSession otherSubjectSession = ownedSession();
        otherSubjectSession.setSubjectId(999L);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(otherSubjectSession));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("答"));

        // 模拟创建出的新会话拥有不同 id
        when(sessionRepository.save(any(RagQaSession.class))).thenAnswer(inv -> {
            RagQaSession s = inv.getArgument(0);
            s.setId(888L);
            return s;
        });

        ask(new AskRequest("本学科问题", SESSION_ID,
                List.of(new AskRequest.HistoryItem("其他学科旧问", "其他学科旧答")), null));

        verify(qaLogRepository, never()).findBySessionIdOrderByIdDesc(eq(SESSION_ID), any(Pageable.class));
        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(same(defaultTarget), anyString(), anyList(), userPrompt.capture());
        assertFalse(userPrompt.getValue().contains("其他学科旧问"));
    }

    @Test
    void ask_disabledOrMissingSubject_emitsErrorWithoutCreatingSessionOrCallingAi() {
        Subject disabled = new Subject();
        disabled.setId(SUBJECT_ID);
        disabled.setName("已停用学科");
        disabled.setStatus(0);
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(disabled));

        List<ServerSentEvent<String>> events = ask(askRequest("测试提问"));

        assertEquals(1, events.size());
        assertEquals("error", events.get(0).event());
        assertTrue(events.get(0).data().contains("学科不存在或已禁用"));
        verifyNoInteractions(aiClient, retriever);
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void ask_crossSubjectAttachment_emitsErrorWithoutCreatingSession() {
        when(attachmentService.buildContext(eq(USER_ID), eq(SUBJECT_ID), any()))
                .thenThrow(new BusinessException(ErrorCode.FORBIDDEN, "附件不属于当前学科"));

        List<ServerSentEvent<String>> events = ask(new AskRequest("看附件", null, null,
                List.of(new AskRequest.AttachmentRef(55L, "/api/files/55/download", "other.pdf"))));

        ServerSentEvent<String> last = events.get(events.size() - 1);
        assertEquals("error", last.event());
        assertTrue(last.data().contains("附件不属于当前学科"));
        verifyNoInteractions(aiClient, retriever);
        verify(sessionRepository, never()).save(any());
    }

    @Test
    void streamError_emitsErrorEvent() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段", "内容")));
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(Flux.error(new RuntimeException("网关超时")));

        List<ServerSentEvent<String>> events = ask(askRequest("问题"));

        List<ServerSentEvent<String>> core = coreEvents(events);
        assertEquals("session", core.get(0).event());
        assertEquals("sources", core.get(1).event());
        assertEquals("error", core.get(core.size() - 1).event());
        assertTrue(events.get(events.size() - 1).data().contains("网关超时"));
        // 首问即失败：本次新建且无消息的空会话应被异步回收
        verify(sessionRepository, timeout(2000)).deleteById(SESSION_ID);
    }

    @Test
    void streamError_onExistingSession_doesNotDeleteSession() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(ownedSession()));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt())).thenReturn(List.of());
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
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
        when(attachmentService.buildContext(eq(USER_ID), eq(SUBJECT_ID), any())).thenReturn(new AttachmentContext(
                "附件[1]（文件名：Main.java）内容：\npublic class Main {}\n\n", List.of()));
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("这段代码定义了 Main 类"));

        List<ServerSentEvent<String>> events = ask(new AskRequest("这个文件写了什么？", null, null,
                List.of(new AskRequest.AttachmentRef("/upload/2026/07/08/a.java", "Main.java"))));

        // 无命中但有附件：核心事件 session 后不发 sources、不走固定答复，直接生成
        List<ServerSentEvent<String>> core = coreEvents(events);
        assertEquals(List.of("session", "delta", "done"), core.stream().map(ServerSentEvent::event).toList());
        assertTrue(events.stream().anyMatch(e -> "stage".equals(e.event()) && e.data().contains("attachments")));

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(same(defaultTarget), anyString(), anyList(), userPrompt.capture());
        assertTrue(userPrompt.getValue().contains("public class Main"));
        assertTrue(userPrompt.getValue().contains("这个文件写了什么？"));
    }

    @Test
    void imageAttachment_callsLlmWithMultimodalImagesAndPrompt() {
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("关键词");
        when(retriever.retrieve(eq(SUBJECT_ID), anyString(), anyInt()))
                .thenReturn(List.of(snippet("片段", "内容")));
        Object imageBlock = ChatCompletionRequest.ImageBlock.base64("image/png", "aGk=");
        when(attachmentService.buildContext(eq(USER_ID), eq(SUBJECT_ID), any())).thenReturn(new AttachmentContext(
                "附件[1]（文件名：题目.png）为图片，已作为图像输入提供。\n\n", List.of(imageBlock)));
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString())).thenReturn(contentFlux("图中"));

        List<ServerSentEvent<String>> events = ask(new AskRequest("图里的题怎么解？", null, null,
                List.of(new AskRequest.AttachmentRef("/upload/2026/07/08/b.png", "题目.png"))));

        assertEquals("done", events.get(events.size() - 1).event());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AiClient.ImageInput>> imagesCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(same(defaultTarget), anyString(), imagesCaptor.capture(), promptCaptor.capture());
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

    @Test
    void ask_withExplicitReferences_usesScopedRetrievalAndInjectsScopeIntoPrompts() {
        List<AskRequest.ContextRef> refs = List.of(
                new AskRequest.ContextRef(AskRequest.ContextRef.ReferenceType.RESOURCE, 12L),
                new AskRequest.ContextRef(AskRequest.ContextRef.ReferenceType.QUESTION_SET, 34L));
        RetrievalScope scope = new RetrievalScope(List.of(12L), List.of(34L), true);
        when(referenceService.resolve(SUBJECT_ID, refs, "总结核心考点"))
                .thenReturn(new ResolvedReferences(scope, List.of("讲义《第1章 操作系统概述》", "题库《期中练习》")));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString()))
                .thenReturn("操作系统 考点");
        Snippet hit = new Snippet("BLOCK", 101L, 12L, "操作系统功能", "【讲义：《第1章 操作系统概述》】\n系统资源管理", 5.0);
        when(retriever.retrieve(SUBJECT_ID, "操作系统 考点", AssistantService.SCOPED_TOP_K, scope))
                .thenReturn(List.of(hit));
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(contentFlux("核心考点如下 [1]"));

        AskRequest req = new AskRequest("总结核心考点", null, null, null, null, null, null, refs);
        List<ServerSentEvent<String>> events = ask(req);

        assertEquals(List.of("session", "sources", "delta", "done"),
                coreEvents(events).stream().map(ServerSentEvent::event).toList());
        verify(retriever).retrieve(SUBJECT_ID, "操作系统 考点", AssistantService.SCOPED_TOP_K, scope);
        verify(retriever, never()).retrieve(eq(SUBJECT_ID), anyString(), eq(AssistantService.TOP_K));

        ArgumentCaptor<String> sysCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userCap = ArgumentCaptor.forClass(String.class);
        verify(aiClient).chatCompletionStreamDetailed(eq(defaultTarget), sysCap.capture(), eq(List.of()), userCap.capture());
        assertTrue(sysCap.getValue().contains("讲义《第1章 操作系统概述》"));
        assertTrue(sysCap.getValue().contains("题库《期中练习》"));
        assertTrue(userCap.getValue().contains("学生通过 @ 指定的参考范围：讲义《第1章 操作系统概述》"));
    }

    @Test
    void ask_withInvalidReference_failsExplicitlyWithoutCreatingSessionOrCallingAi() {
        List<AskRequest.ContextRef> refs = List.of(
                new AskRequest.ContextRef(AskRequest.ContextRef.ReferenceType.RESOURCE, 999L));
        when(referenceService.resolve(SUBJECT_ID, refs, "讲讲这篇"))
                .thenThrow(new BusinessException(ErrorCode.PARAM_ERROR, "所引用的讲义不存在、不属于当前学科或尚未发布"));

        AskRequest req = new AskRequest("讲讲这篇", null, null, null, null, null, null, refs);
        List<ServerSentEvent<String>> events = ask(req);

        assertEquals(1, events.size());
        assertEquals("error", events.get(0).event());
        assertTrue(events.get(0).data().contains("所引用的讲义不存在"));
        verifyNoInteractions(sessionRepository, retriever, aiClient);
    }

    @Test
    void referenceOptions_delegatesToReferenceService() {
        AssistantReferenceOptionsVO expected = new AssistantReferenceOptionsVO(
                List.of(new AssistantReferenceOptionsVO.ResourceItem(1L, "第1章", 3)),
                List.of(new AssistantReferenceOptionsVO.QuestionSetItem(2L, "第1章习题", 15)));
        when(referenceService.listOptions(SUBJECT_ID)).thenReturn(expected);

        assertEquals(expected, service.referenceOptions(SUBJECT_ID));
    }

    @Test
    void ask_streamsStagedProgressAndLiveReasoningChunksBeforeAnswerDeltas() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(ownedSession()));
        when(aiClient.chatCompletion(any(AiCallTarget.class), anyString(), anyString())).thenReturn("进程 线程");
        when(retriever.retrieve(eq(SUBJECT_ID), eq("进程 线程"), eq(AssistantService.TOP_K)))
                .thenReturn(List.of(snippet("进程与线程", "进程是资源分配的基本单位")));
        when(aiClient.chatCompletionStreamDetailed(any(AiCallTarget.class), anyString(), anyList(), anyString()))
                .thenReturn(Flux.just(
                        AiClient.StreamChunk.reasoning("先对比资源分配与调度粒度，"),
                        AiClient.StreamChunk.reasoning("再总结通信与切换开销。"),
                        AiClient.StreamChunk.content("进程是资源分配的基本单位 [1]，"),
                        AiClient.StreamChunk.content("线程是调度的基本单位。")));

        List<ServerSentEvent<String>> events = ask(new AskRequest("比较进程与线程", SESSION_ID, null, null));

        // 续聊不重新调用标题生成（仅 1 次查询改写）
        verify(aiClient, times(1)).chatCompletion(any(AiCallTarget.class), anyString(), anyString());

        List<String> eventNames = events.stream().map(ServerSentEvent::event).toList();
        assertTrue(eventNames.contains("stage"));
        assertTrue(eventNames.contains("reasoning"));
        int firstReasoningIdx = eventNames.indexOf("reasoning");
        int firstDeltaIdx = eventNames.indexOf("delta");
        assertTrue(firstReasoningIdx > 0 && firstReasoningIdx < firstDeltaIdx);
        assertTrue(events.subList(0, firstDeltaIdx).stream()
                .anyMatch(e -> "stage".equals(e.event()) && e.data().contains("\"id\":\"thinking\"") && e.data().contains("\"status\":\"done\"")));
        assertEquals("done", eventNames.get(eventNames.size() - 1));
    }

    @Test
    void normalizeGeneratedTitle_stripsThinkTagsQuotesPrefixesAndPunctuation() {
        assertEquals("进程通信方式与意义",
                AssistantService.normalizeGeneratedTitle("  标题：「进程通信方式与意义」。  "));
        assertEquals("实时调度算法解析",
                AssistantService.normalizeGeneratedTitle("<think>思考一下起个好名字</think>\n**《实时调度算法解析》**！"));
        assertNull(AssistantService.normalizeGeneratedTitle("<think>未闭合的思考内容"));
        assertNull(AssistantService.normalizeGeneratedTitle("   "));
        assertNull(AssistantService.normalizeGeneratedTitle("？"));
    }
}
