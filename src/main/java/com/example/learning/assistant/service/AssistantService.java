package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.assistant.dto.AskRequest;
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
import com.example.learning.common.result.ErrorCode;
import com.example.learning.subject.entity.Subject;
import com.example.learning.subject.repository.SubjectRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import reactor.core.scheduler.Schedulers;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 学科 AI 助教（RAG）：LLM 查询改写 → 全文检索 TopK（学习资料+题库）→ 引用编号 Prompt → 流式回答。
 * SSE 事件：session（会话 id，新会话由首问自动创建）→ sources（命中片段 JSON，零命中不发）→ delta*n → done。
 * 有命中时回答贴合资料并引用编号；零命中时基于模型通用知识回答并向学生声明未引用学科资料。
 * 支持随问题携带附件：文档抽取文本拼入提示词，图片走多模态 content block。
 * 历史回溯以「会话」组织：列表 / 会话内消息 / 重命名 / 删除。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssistantService {

    static final int TOP_K = 6;
    /** 会话列表上限（按最近活跃倒序） */
    static final int MAX_SESSIONS = 100;
    /** 单次加载的会话内消息上限（取最近 N 条，防止长会话一次拉爆） */
    static final int MAX_SESSION_MESSAGES = 200;
    /** 新会话标题取首问前缀的最大长度 */
    static final int TITLE_MAX_LEN = 20;
    /** 注入提示词的最近历史问答轮数（仅从服务端本学科会话日志读取） */
    static final int MAX_HISTORY_ROUNDS = 3;

    private final AiClient aiClient;
    private final UserAiConfigService userAiConfigService;
    private final Retriever retriever;
    private final RagQaLogRepository qaLogRepository;
    private final RagQaSessionRepository sessionRepository;
    private final AssistantAttachmentService attachmentService;
    private final SubjectRepository subjectRepository;
    private final ObjectMapper objectMapper;

    public Flux<ServerSentEvent<String>> ask(Long userId, Long subjectId, AskRequest request) {
        // 查询改写/检索/附件解析/建会话都是阻塞操作，defer + boundedElastic 避免占死请求线程
        return Flux.defer(() -> doAsk(userId, subjectId, request))
                .subscribeOn(Schedulers.boundedElastic());
    }

    private Flux<ServerSentEvent<String>> doAsk(Long userId, Long subjectId, AskRequest request) {
        final AiCallTarget target;
        try {
            target = userAiConfigService.requireActiveTarget(
                    userId, request.providerId(), request.model(), request.reasoningEffort());
        } catch (BusinessException e) {
            return Flux.just(sse("error", e.getMessage()));
        }

        Subject subject = subjectRepository.findById(subjectId)
                .filter(s -> Integer.valueOf(1).equals(s.getStatus()))
                .orElse(null);
        if (subject == null) {
            return Flux.just(sse("error", "学科不存在或已禁用"));
        }
        String subjectName = subject.getName();

        final AttachmentContext attachments;
        try {
            attachments = attachmentService.buildContext(userId, subjectId, request.attachments());
        } catch (BusinessException e) {
            return Flux.just(sse("error", e.getMessage()));
        }

        RagQaSession session = resolveSession(userId, subjectId, request);
        // 续聊复用已有会话；否则本次新建（失败/中断时需要回收，避免空会话堆积）
        boolean createdNew = !session.getId().equals(request.sessionId());
        // 多轮历史一律从当前用户+本学科的持久化会话读取，忽略客户端透传的 history，防止跨学科串台或伪造上下文
        List<RagQaLog> recentHistory = createdNew ? List.of() : loadRecentHistory(session.getId());
        String query = rewriteQuery(target, subjectName, request.question());
        List<Snippet> snippets = retriever.retrieve(subjectId, query, TOP_K);

        StringBuilder full = new StringBuilder();
        Flux<ServerSentEvent<String>> sessionEvent = Flux.just(sse("session", toJson(Map.of(
                "id", session.getId(),
                "title", session.getTitle(),
                "modelLabel", target.displayLabel()))));
        Flux<ServerSentEvent<String>> sourcesEvent = snippets.isEmpty()
                ? Flux.empty()
                : Flux.just(sse("sources", toJson(snippets)));
        return sessionEvent
                .concatWith(sourcesEvent)
                .concatWith(streamAnswer(target, subjectName, request, snippets, attachments, recentHistory)
                        .doOnNext(full::append)
                        .map(delta -> sse("delta", delta)))
                .concatWith(Mono.fromCallable(() -> {
                            saveLog(session, request.question(), query, snippets, full.toString(), target.displayLabel());
                            return sse("done", "");
                        })
                        // AI 流的完成信号来自 WebClient 的 Netty 事件循环，落库须切换到阻塞线程池
                        .subscribeOn(Schedulers.boundedElastic()))
                // 注意在 onErrorResume 之前挂：错误被兜底转为 error 事件后终止信号是 complete
                .doFinally(signal -> {
                    if (createdNew && signal != SignalType.ON_COMPLETE) {
                        cleanupEmptySession(session.getId());
                    }
                })
                .onErrorResume(e -> {
                    log.error("AI助教回答失败, subjectId={}", subjectId, e);
                    return Flux.just(sse("error", e.getMessage() == null ? "AI服务调用失败" : e.getMessage()));
                });
    }

    /** 首问失败或中途取消时回收本次新建、且尚无消息的会话，避免历史面板堆积空会话 */
    private void cleanupEmptySession(Long sessionId) {
        Mono.fromRunnable(() -> {
                    try {
                        if (!qaLogRepository.existsBySessionId(sessionId)) {
                            sessionRepository.deleteById(sessionId);
                        }
                    } catch (Exception e) {
                        log.warn("空会话清理失败, sessionId={}: {}", sessionId, e.getMessage());
                    }
                })
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe();
    }

    /** 定位本次提问所属会话：sessionId 有效则续聊；为空（或已被删除/非本人）则以首问前缀为题新建 */
    private RagQaSession resolveSession(Long userId, Long subjectId, AskRequest request) {
        if (request.sessionId() != null) {
            RagQaSession owned = sessionRepository.findById(request.sessionId())
                    .filter(s -> s.getUserId().equals(userId) && s.getSubjectId().equals(subjectId))
                    .orElse(null);
            if (owned != null) {
                return owned;
            }
        }
        RagQaSession created = new RagQaSession();
        created.setUserId(userId);
        created.setSubjectId(subjectId);
        created.setTitle(deriveTitle(request.question()));
        return sessionRepository.save(created);
    }

    /** 新会话标题：取首问压缩空白后的前 20 个字符（按码点截断，避免劈开 emoji 代理对） */
    private String deriveTitle(String question) {
        String compact = question.strip().replaceAll("\\s+", " ");
        if (compact.codePointCount(0, compact.length()) <= TITLE_MAX_LEN) {
            return compact;
        }
        return compact.substring(0, compact.offsetByCodePoints(0, TITLE_MAX_LEN));
    }

    // ---- 会话管理 ----

    public List<QaSessionVO> sessions(Long userId, Long subjectId) {
        return sessionRepository
                .findByUserIdAndSubjectIdOrderByUpdatedAtDesc(userId, subjectId, PageRequest.of(0, MAX_SESSIONS))
                .stream()
                .map(s -> new QaSessionVO(s.getId(), s.getTitle(), s.getCreatedAt(), s.getUpdatedAt()))
                .toList();
    }

    /** 会话内消息（时间正序，最多最近 {@link #MAX_SESSION_MESSAGES} 条），仅本人且须属于该学科 */
    public List<QaHistoryItemVO> sessionMessages(Long userId, Long subjectId, Long sessionId) {
        requireOwnedSession(userId, subjectId, sessionId);
        List<RagQaLog> logs = new ArrayList<>(qaLogRepository.findBySessionIdOrderByIdDesc(
                sessionId, PageRequest.of(0, MAX_SESSION_MESSAGES)));
        Collections.reverse(logs);
        return logs.stream()
                .map(l -> new QaHistoryItemVO(l.getId(), l.getQuestion(), l.getAnswer(),
                        parseSnippets(l.getHitSnippetsJson()), l.getCreatedAt(), l.getModelLabel()))
                .toList();
    }

    public void renameSession(Long userId, Long subjectId, Long sessionId, String title) {
        RagQaSession session = requireOwnedSession(userId, subjectId, sessionId);
        session.setTitle(title.strip());
        sessionRepository.save(session);
    }

    @Transactional
    public void deleteSession(Long userId, Long subjectId, Long sessionId) {
        RagQaSession session = requireOwnedSession(userId, subjectId, sessionId);
        qaLogRepository.deleteBySessionId(sessionId);
        sessionRepository.delete(session);
    }

    /** 会话须存在、属于当前用户，且挂在 URL 声明的学科下（保持 REST 层级语义一致） */
    private RagQaSession requireOwnedSession(Long userId, Long subjectId, Long sessionId) {
        return sessionRepository.findById(sessionId)
                .filter(s -> s.getUserId().equals(userId) && s.getSubjectId().equals(subjectId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "会话不存在"));
    }

    private List<Snippet> parseSnippets(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Snippet>>() {
            });
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    /** 从当前本学科会话加载最近 N 轮持久化对话（反转为时间正序）。 */
    private List<RagQaLog> loadRecentHistory(Long sessionId) {
        List<RagQaLog> logs = new ArrayList<>(qaLogRepository.findBySessionIdOrderByIdDesc(
                sessionId, PageRequest.of(0, MAX_HISTORY_ROUNDS)));
        Collections.reverse(logs);
        return logs;
    }

    /** 按用户个人配置流式作答（纯文本或图片多模态）。 */
    private Flux<String> streamAnswer(AiCallTarget target, String subjectName, AskRequest request,
                                      List<Snippet> snippets, AttachmentContext attachments,
                                      List<RagQaLog> recentHistory) {
        String system = systemPrompt(subjectName, !snippets.isEmpty(), !attachments.isEmpty());
        String prompt = userPrompt(request, snippets, attachments.text(), recentHistory);
        return aiClient.chatCompletionStream(target, system, attachments.images(), prompt);
    }

    /**
     * LLM 查询改写：结合当前学科语境，将口语问题改写为检索关键词。
     * 使用当前用户配置，单次调用失败时仅降级为原句检索，绝不回落服务端默认 Key。
     */
    String rewriteQuery(AiCallTarget target, String subjectName, String question) {
        try {
            AiCallTarget rewriteTarget = new AiCallTarget(
                    target.protocol(), target.baseUrl(), target.apiKey(), target.model(),
                    com.example.learning.ai.dto.ReasoningEffort.LOW, target.providerName());
            String rewriteSystem = """
                    你是「%s」学科知识库的检索查询改写器。请结合该学科语境，把用户的口语化问题改写为适合全文检索的 3-5 个中文关键词，
                    关键词之间用空格分隔，每个关键词至少 2 个字。只输出关键词，不要任何解释。
                    """.formatted(subjectName);
            String rewritten = aiClient.chatCompletion(rewriteTarget, rewriteSystem, question);
            String cleaned = rewritten == null ? "" : rewritten.strip().replaceAll("\\s+", " ");
            if (cleaned.isEmpty()) {
                return question;
            }
            return cleaned.length() > 100 ? cleaned.substring(0, 100) : cleaned;
        } catch (Exception e) {
            log.warn("查询改写失败，降级用原句检索: {}", e.getMessage());
            return question;
        }
    }

    /**
     * 系统提示词按当前学科与检索/附件情况组合：
     * 注入当前学科身份约束术语口径；有命中片段（学习资料+题库）→ 贴合资料回答并引用编号；
     * 零命中 → 基于通用知识正常回答，但开头向学生声明未引用本学科资料并在超纲时提醒。
     */
    private String systemPrompt(String subjectName, boolean hasSnippets, boolean hasAttachments) {
        StringBuilder sb = new StringBuilder("""
                你当前担任「%s」学科的专属 AI 助教，请用 Markdown 回答学生问题，条理清晰、面向学生讲解。

                要求：
                - 始终立足「%s」学科语境理解术语和概念；遇到跨学科多义词时优先按本学科含义解释。
                """.formatted(subjectName, subjectName));
        if (hasSnippets) {
            sb.append("- 优先依据提供的编号资料片段（学习资料与题库题目）回答，回答要贴合资料内容，引用资料时在句末标注编号，如 [1]、[2]。\n");
            sb.append("- 资料未覆盖的部分可以用你自己的知识补充，但需自然注明该部分为资料外的补充说明。\n");
        } else {
            sb.append("- 本学科资料库中没有与该问题直接相关的内容：请基于你自己的知识正常、完整地回答问题，并在回答开头用一句话说明本次回答未引用本学科资料（例如「说明：本学科资料中暂无直接相关内容，以下回答基于通用知识。」）。若问题明显超出「")
                    .append(subjectName)
                    .append("」学科范围，也请在开头提醒学生。\n");
        }
        if (hasAttachments) {
            sb.append("- 学生随问题上传了附件（图片已作为图像输入提供），可直接结合附件内容回答；附件内容无需标注引用编号。\n");
        }
        sb.append("- 不确定的内容如实说明，不要编造。\n");
        return sb.toString();
    }

    private String userPrompt(AskRequest request, List<Snippet> snippets, String attachmentText,
                              List<RagQaLog> recentHistory) {
        StringBuilder sb = new StringBuilder();
        if (!snippets.isEmpty()) {
            sb.append("资料片段：\n");
            for (int i = 0; i < snippets.size(); i++) {
                sb.append('[').append(i + 1).append("] ").append(snippets.get(i).text()).append("\n\n");
            }
        }
        if (!attachmentText.isEmpty()) {
            sb.append("学生上传附件：\n").append(attachmentText);
        }
        if (recentHistory != null && !recentHistory.isEmpty()) {
            sb.append("最近对话：\n");
            recentHistory.stream()
                    .limit(MAX_HISTORY_ROUNDS)
                    .forEach(h -> sb.append("问：").append(h.getQuestion())
                            .append("\n答：").append(abbreviate(h.getAnswer())).append('\n'));
            sb.append('\n');
        }
        sb.append("学生问题：").append(request.question());
        return sb.toString();
    }

    private String abbreviate(String answer) {
        if (answer == null) {
            return "";
        }
        return answer.length() <= 200 ? answer : answer.substring(0, 200) + "…";
    }

    private void saveLog(RagQaSession session, String question, String query,
                         List<Snippet> snippets, String answer, String modelLabel) {
        try {
            RagQaLog qaLog = new RagQaLog();
            qaLog.setUserId(session.getUserId());
            qaLog.setSubjectId(session.getSubjectId());
            qaLog.setSessionId(session.getId());
            qaLog.setQuestion(question);
            qaLog.setRewrittenQuery(query);
            qaLog.setHitSnippetsJson(toJson(snippets));
            qaLog.setAnswer(answer);
            qaLog.setModelLabel(modelLabel);
            qaLogRepository.save(qaLog);
            // 只刷新活跃时间使会话排到列表最前；不回存整实体，防止覆盖流式期间的重命名
            sessionRepository.touch(session.getId(), LocalDateTime.now());
        } catch (Exception e) {
            log.warn("问答日志落库失败: {}", e.getMessage());
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return value instanceof List ? "[]" : "{}";
        }
    }

    private ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }
}
