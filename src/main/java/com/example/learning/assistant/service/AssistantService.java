package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AssistantReferenceOptionsVO;
import com.example.learning.assistant.dto.QaHistoryItemVO;
import com.example.learning.assistant.dto.QaSessionVO;
import com.example.learning.assistant.entity.RagQaLog;
import com.example.learning.assistant.entity.RagQaSession;
import com.example.learning.assistant.repository.RagQaLogRepository;
import com.example.learning.assistant.repository.RagQaSessionRepository;
import com.example.learning.assistant.retrieve.Retriever;
import com.example.learning.assistant.retrieve.Snippet;
import com.example.learning.assistant.service.AssistantAttachmentService.AttachmentContext;
import com.example.learning.assistant.service.AssistantReferenceService.ResolvedReferences;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
    /** 用户显式通过「@」指定讲义/题库时的片段上限（支持覆盖多份指定资料或完整讲义章节） */
    static final int SCOPED_TOP_K = 10;
    /** 会话列表上限（按最近活跃倒序） */
    static final int MAX_SESSIONS = 100;
    /** 单次加载的会话内消息上限（取最近 N 条，防止长会话一次拉爆） */
    static final int MAX_SESSION_MESSAGES = 200;
    /** 新会话标题的最大码点长度 */
    static final int TITLE_MAX_LEN = 20;
    /** 注入提示词的最近历史问答轮数（仅从服务端本学科会话日志读取） */
    static final int MAX_HISTORY_ROUNDS = 3;
    /** 并行 AI 标题生成在检索完成后的最多额外等待时长（毫秒），超时不阻塞首字流式输出 */
    static final long TITLE_WAIT_TIMEOUT_MS = 1800L;

    private static final Pattern THINK_BLOCK_PATTERN = Pattern.compile("(?s)<think>.*?</think>");
    private static final Pattern TITLE_PREFIX_PATTERN = Pattern.compile("^(?:对话标题|会话标题|标题|主题)[：:]\\s*");

    private final AiClient aiClient;
    private final UserAiConfigService userAiConfigService;
    private final Retriever retriever;
    private final RagQaLogRepository qaLogRepository;
    private final RagQaSessionRepository sessionRepository;
    private final AssistantAttachmentService attachmentService;
    private final AssistantReferenceService referenceService;
    private final SubjectRepository subjectRepository;
    private final ObjectMapper objectMapper;

    /** 查询学科下可供「@」引用的已发布讲义与题库。 */
    public AssistantReferenceOptionsVO referenceOptions(Long subjectId) {
        return referenceService.listOptions(subjectId);
    }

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

        final ResolvedReferences resolvedRefs;
        try {
            resolvedRefs = referenceService.resolve(subjectId, request.references(), request.question());
        } catch (BusinessException e) {
            return Flux.just(sse("error", e.getMessage()));
        }

        // 先检查是否续聊；若为新会话，将在检索准备阶段并行调用模型生成言简意赅的标题
        RagQaSession existingSession = findOwnedSession(userId, subjectId, request.sessionId());
        boolean createdNew = (existingSession == null);
        boolean hasAttachments = request.attachments() != null && !request.attachments().isEmpty();

        AtomicReference<AttachmentContext> attachmentsRef = new AtomicReference<>(new AttachmentContext("", List.of()));
        AtomicReference<String> queryRef = new AtomicReference<>(request.question());
        AtomicReference<List<Snippet>> snippetsRef = new AtomicReference<>(List.of());
        AtomicReference<RagQaSession> sessionRef = new AtomicReference<>(existingSession);
        AtomicReference<String> fallbackTitleRef = new AtomicReference<>(null);
        AtomicReference<CompletableFuture<String>> titleFutureRef = new AtomicReference<>(null);
        StringBuilder full = new StringBuilder();

        // 阶段 1（可选）：解析上传附件
        Flux<ServerSentEvent<String>> attachmentStage = hasAttachments
                ? Flux.just(stageEvent("attachments", "running", "正在解析上传的附件…", null))
                .concatWith(Mono.fromCallable(() -> {
                            AttachmentContext ctx = attachmentService.buildContext(userId, subjectId, request.attachments());
                            attachmentsRef.set(ctx);
                            String names = request.attachments().stream()
                                    .map(AskRequest.AttachmentRef::name)
                                    .filter(Objects::nonNull)
                                    .filter(n -> !n.isBlank())
                                    .collect(Collectors.joining("、"));
                            return stageEvent("attachments", "done",
                                    "已完成附件解析（" + request.attachments().size() + " 份）",
                                    names.isEmpty() ? null : names);
                        })
                        .subscribeOn(Schedulers.boundedElastic()))
                : Mono.fromCallable(() -> {
                            attachmentsRef.set(attachmentService.buildContext(userId, subjectId, request.attachments()));
                            return "";
                        })
                        .subscribeOn(Schedulers.boundedElastic())
                        .thenMany(Flux.empty());

        // 阶段 2：理解问题并提炼检索关键词（新会话同时并行生成言简意赅的会话标题，避免阻塞首字输出）
        Flux<ServerSentEvent<String>> rewriteStage = Flux.defer(() -> {
            if (createdNew) {
                titleFutureRef.set(startTitleGeneration(target, subjectName, request.question(), resolvedRefs));
            }
            return Flux.just(stageEvent("rewrite", "running", "正在理解问题并提炼检索关键词…", null))
                    .concatWith(Mono.fromCallable(() -> {
                                String query = rewriteQuery(target, subjectName, request.question());
                                queryRef.set(query);
                                return stageEvent("rewrite", "done",
                                        "已完成问题理解与检索词提炼",
                                        "检索词：" + query);
                            })
                            .subscribeOn(Schedulers.boundedElastic()));
        });

        // 阶段 3：检索指定讲义/题库或本学科全部资料
        Flux<ServerSentEvent<String>> retrieveStage = Flux.defer(() -> {
            String runningLabel = resolvedRefs.isScoped()
                    ? "正在检索指定的 " + resolvedRefs.labels().size() + " 份资料…"
                    : "正在检索《" + subjectName + "》讲义与题库…";
            return Flux.just(stageEvent("retrieve", "running", runningLabel, null))
                    .concatWith(Mono.fromCallable(() -> {
                                List<Snippet> snippets = resolvedRefs.isScoped()
                                        ? retriever.retrieve(subjectId, queryRef.get(), SCOPED_TOP_K, resolvedRefs.scope())
                                        : retriever.retrieve(subjectId, queryRef.get(), TOP_K);
                                snippetsRef.set(snippets);
                                String doneLabel;
                                String detail = null;
                                if (snippets.isEmpty()) {
                                    doneLabel = resolvedRefs.isScoped()
                                            ? "所引用的资料中未提取到直接正文片段"
                                            : "未命中直接相关资料，将结合学科通用知识作答";
                                } else {
                                    doneLabel = resolvedRefs.isScoped()
                                            ? "已从指定资料中定位 " + snippets.size() + " 个相关片段"
                                            : "已从本学科资料中命中 " + snippets.size() + " 个相关片段";
                                    detail = formatSnippetOutline(snippets);
                                }
                                return stageEvent("retrieve", "done", doneLabel, detail);
                            })
                            .subscribeOn(Schedulers.boundedElastic()));
        });

        // 阶段 4：落库/推送会话与引用来源 → 启动模型深度思考并流式推送 reasoning 与正式正文 delta
        Flux<ServerSentEvent<String>> answerStage = Flux.defer(() -> {
            RagQaSession session = sessionRef.get();
            if (session == null) {
                String generated = awaitTitle(titleFutureRef.get(), TITLE_WAIT_TIMEOUT_MS);
                String initialTitle;
                if (generated != null) {
                    initialTitle = generated;
                } else {
                    initialTitle = deriveTitle(request.question());
                    fallbackTitleRef.set(initialTitle);
                }
                session = createSession(userId, subjectId, initialTitle);
                sessionRef.set(session);
            }
            // 多轮历史一律从当前用户+本学科的持久化会话读取，忽略客户端透传的 history，防止跨学科串台或伪造上下文
            List<RagQaLog> recentHistory = createdNew ? List.of() : loadRecentHistory(session.getId());
            List<Snippet> snippets = snippetsRef.get();

            Flux<ServerSentEvent<String>> sessionEvent = Flux.just(sse("session", toJson(Map.of(
                    "id", session.getId(),
                    "title", session.getTitle(),
                    "modelLabel", target.displayLabel()))));
            Flux<ServerSentEvent<String>> sourcesEvent = snippets.isEmpty()
                    ? Flux.empty()
                    : Flux.just(sse("sources", toJson(snippets)));
            Flux<ServerSentEvent<String>> thinkingStartEvent = Flux.just(
                    stageEvent("thinking", "running", "模型深度思考中…", null));

            AtomicBoolean thinkingClosed = new AtomicBoolean(false);
            AtomicBoolean hasReasoning = new AtomicBoolean(false);

            Flux<ServerSentEvent<String>> modelEvents = streamAnswerDetailed(
                    target, subjectName, request, snippets, attachmentsRef.get(), recentHistory, resolvedRefs)
                    .concatMapIterable(chunk -> {
                        if (chunk.kind() == AiClient.StreamChunk.Kind.REASONING) {
                            hasReasoning.set(true);
                            return List.of(sse("reasoning", chunk.text()));
                        }
                        full.append(chunk.text());
                        if (thinkingClosed.compareAndSet(false, true)) {
                            String label = hasReasoning.get()
                                    ? "已完成深度思考，正在输出回答"
                                    : "已完成思路组织，正在输出回答";
                            return List.of(
                                    stageEvent("thinking", "done", label, null),
                                    sse("delta", chunk.text()));
                        }
                        return List.of(sse("delta", chunk.text()));
                    });

            return Flux.concat(sessionEvent, sourcesEvent, thinkingStartEvent, modelEvents);
        });

        // 阶段 5：落库日志、若慢速 AI 标题已在流式期间完成则安全回填（不覆盖用户手动重命名），再发送 done
        Flux<ServerSentEvent<String>> finishStage = Flux.defer(() -> Mono.fromCallable(() -> {
                    RagQaSession session = sessionRef.get();
                    saveLog(session, request.question(), queryRef.get(), snippetsRef.get(),
                            full.toString(), target.displayLabel());
                    List<ServerSentEvent<String>> tail = new ArrayList<>(2);
                    String fallback = fallbackTitleRef.get();
                    CompletableFuture<String> future = titleFutureRef.get();
                    if (createdNew && session != null && fallback != null && future != null && future.isDone()) {
                        String lateTitle = future.getNow(null);
                        if (lateTitle != null && !lateTitle.isBlank() && !lateTitle.equals(fallback)) {
                            try {
                                int updated = sessionRepository.updateTitleIfMatches(session.getId(), fallback, lateTitle);
                                if (updated > 0) {
                                    tail.add(sse("session", toJson(Map.of(
                                            "id", session.getId(),
                                            "title", lateTitle,
                                            "modelLabel", target.displayLabel()))));
                                }
                            } catch (Exception e) {
                                log.warn("异步回填会话标题失败, sessionId={}: {}", session.getId(), e.getMessage());
                            }
                        }
                    }
                    tail.add(sse("done", ""));
                    return tail;
                })
                // AI 流的完成信号来自 WebClient 的 Netty 事件循环，落库须切换到阻塞线程池
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapIterable(events -> events));

        return Flux.concat(attachmentStage, rewriteStage, retrieveStage, answerStage, finishStage)
                // 注意在 onErrorResume 之前挂：错误被兜底转为 error 事件后终止信号是 complete
                .doFinally(signal -> {
                    CompletableFuture<String> future = titleFutureRef.get();
                    if (future != null && !future.isDone()) {
                        future.cancel(true);
                    }
                    RagQaSession session = sessionRef.get();
                    if (createdNew && signal != SignalType.ON_COMPLETE && session != null && session.getId() != null) {
                        cleanupEmptySession(session.getId());
                    }
                })
                .onErrorResume(e -> {
                    if (e instanceof BusinessException be) {
                        return Flux.just(sse("error", be.getMessage()));
                    }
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

    /** 校验并查找归属当前用户与当前学科的已有会话；不存在或越权返回 null（由上层新建会话）。 */
    private RagQaSession findOwnedSession(Long userId, Long subjectId, Long sessionId) {
        if (sessionId == null) {
            return null;
        }
        return sessionRepository.findById(sessionId)
                .filter(s -> s.getUserId().equals(userId) && s.getSubjectId().equals(subjectId))
                .orElse(null);
    }

    private RagQaSession createSession(Long userId, Long subjectId, String title) {
        RagQaSession created = new RagQaSession();
        created.setUserId(userId);
        created.setSubjectId(subjectId);
        created.setTitle(title);
        return sessionRepository.save(created);
    }

    /** 在弹性阻塞线程池上并行生成新会话的简洁标题，失败返回 null 以回退首问截断。 */
    private CompletableFuture<String> startTitleGeneration(AiCallTarget target,
                                                           String subjectName,
                                                           String question,
                                                           ResolvedReferences resolvedRefs) {
        return Mono.fromCallable(() -> generateSessionTitle(target, subjectName, question, resolvedRefs))
                .subscribeOn(Schedulers.boundedElastic())
                .toFuture();
    }

    private String awaitTitle(CompletableFuture<String> future, long timeoutMs) {
        if (future == null) {
            return null;
        }
        try {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 调用当前用户配置的模型（低思考强度）根据首问提示词提炼言简意赅的对话标题；
     * 异常或空响应返回 null，由调用方安全回退至首问前缀。
     */
    String generateSessionTitle(AiCallTarget target,
                                String subjectName,
                                String question,
                                ResolvedReferences resolvedRefs) {
        try {
            AiCallTarget titleTarget = new AiCallTarget(
                    target.protocol(), target.baseUrl(), target.apiKey(), target.model(),
                    com.example.learning.ai.dto.ReasoningEffort.LOW, target.providerName());
            String system = """
                    你是「%s」学科 AI 助教的对话标题生成器。请根据用户的首条提问，提炼一个言简意赅的中文对话标题。
                    要求：
                    - 准确概括核心知识点或任务主题，控制在 6～16 个字以内，最多不超过 20 字。
                    - 直接输出标题本身，不要加引号、书名号、前缀（如「标题：」）、序号、Markdown 符号或句末标点。
                    - 忽略「请帮我」「根据讲义回答我下面的问题」等客套话，直击核心主题。
                    """.formatted(subjectName);
            StringBuilder user = new StringBuilder();
            if (resolvedRefs != null && resolvedRefs.isScoped()) {
                user.append("用户引用资料：").append(String.join("、", resolvedRefs.labels())).append('\n');
            }
            user.append("用户提问：").append(question);
            String raw = aiClient.chatCompletion(titleTarget, system, user.toString());
            return normalizeGeneratedTitle(raw);
        } catch (Exception e) {
            log.warn("AI 生成会话标题失败，回退首问前缀: {}", e.getMessage());
            return null;
        }
    }

    /** 清洗模型生成的对话标题：剥离 think 块、引号/前缀/末尾标点，并按码点截断在 20 字内。 */
    static String normalizeGeneratedTitle(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = THINK_BLOCK_PATTERN.matcher(raw).replaceAll("");
        if (cleaned.contains("<think>")) {
            return null;
        }
        String firstLine = cleaned.lines()
                .map(String::strip)
                .filter(l -> !l.isEmpty())
                .findFirst()
                .orElse("");
        if (firstLine.isEmpty()) {
            return null;
        }
        firstLine = firstLine.replaceAll("^[#*`\\-\\s]+", "");
        firstLine = TITLE_PREFIX_PATTERN.matcher(firstLine).replaceFirst("");
        // 迭代剥离外层 Markdown 粗体、引号/书名号及句末标点（如 **《标题》**！或 「标题」。）
        String prev;
        do {
            prev = firstLine;
            firstLine = firstLine.replaceAll("[。！？.!?：:；;，,]+$", "")
                    .replaceAll("^[#*`「『《\"'“‘\\s]+", "")
                    .replaceAll("[#*`」』》\"'”’\\s]+$", "")
                    .strip();
        } while (!firstLine.equals(prev));
        firstLine = firstLine.replaceAll("\\s+", " ").strip();
        if (firstLine.codePointCount(0, firstLine.length()) < 2) {
            return null;
        }
        return truncateByCodePoints(firstLine, TITLE_MAX_LEN);
    }

    /** 兜底标题：取首问压缩空白后的前 20 个码点（避免劈开 emoji 代理对） */
    private String deriveTitle(String question) {
        String compact = question.strip().replaceAll("\\s+", " ");
        return truncateByCodePoints(compact, TITLE_MAX_LEN);
    }

    private static String truncateByCodePoints(String text, int maxCodePoints) {
        if (text.codePointCount(0, text.length()) <= maxCodePoints) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }

    private ServerSentEvent<String> stageEvent(String id, String status, String label, String detail) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("status", status);
        payload.put("label", label);
        if (detail != null && !detail.isBlank()) {
            payload.put("detail", detail);
        }
        return sse("stage", toJson(payload));
    }

    private String formatSnippetOutline(List<Snippet> snippets) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < snippets.size(); i++) {
            Snippet s = snippets.get(i);
            if (i > 0) {
                sb.append('\n');
            }
            String kind = switch (s.sourceType()) {
                case "BLOCK" -> "讲义";
                case "QUESTION" -> "题库";
                default -> "资料";
            };
            sb.append(i + 1).append(". [").append(kind).append("] ").append(s.title());
        }
        return sb.toString();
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

    /** 按用户个人配置流式作答（保留模型实时思考流与正式回答流，支持纯文本或图片多模态）。 */
    private Flux<AiClient.StreamChunk> streamAnswerDetailed(AiCallTarget target, String subjectName, AskRequest request,
                                                            List<Snippet> snippets, AttachmentContext attachments,
                                                            List<RagQaLog> recentHistory, ResolvedReferences resolvedRefs) {
        String system = systemPrompt(subjectName, !snippets.isEmpty(), !attachments.isEmpty(), resolvedRefs);
        String prompt = userPrompt(request, snippets, attachments.text(), recentHistory, resolvedRefs);
        return aiClient.chatCompletionStreamDetailed(target, system, attachments.images(), prompt);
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
    private String systemPrompt(String subjectName, boolean hasSnippets, boolean hasAttachments,
                                ResolvedReferences resolvedRefs) {
        StringBuilder sb = new StringBuilder("""
                你当前担任「%s」学科的专属 AI 助教，请用 Markdown 回答学生问题，条理清晰、面向学生讲解。

                要求：
                - 始终立足「%s」学科语境理解术语和概念；遇到跨学科多义词时优先按本学科含义解释。
                """.formatted(subjectName, subjectName));
        boolean scoped = resolvedRefs != null && resolvedRefs.isScoped();
        if (scoped) {
            sb.append("- 学生本次显式通过「@」指定了参考范围：")
                    .append(String.join("、", resolvedRefs.labels()))
                    .append("。请严格以所提供片段为准，不要臆造未引用资料的内容。\n");
        }
        if (hasSnippets) {
            sb.append("- 优先依据提供的编号资料片段（学习资料与题库题目）回答，回答要贴合资料内容，引用资料时在句末标注编号，如 [1]、[2]。\n");
            sb.append(scoped
                    ? "- 若所引用的资料片段未覆盖问题的部分内容，请明确说明「所引用资料中未提及该部分」后再做必要补充。\n"
                    : "- 资料未覆盖的部分可以用你自己的知识补充，但需自然注明该部分为资料外的补充说明。\n");
        } else if (scoped) {
            sb.append("- 学生指定的参考资料中暂无可提取的正文片段：请在开头如实说明指定资料暂无可用内容，再结合通用知识尽量回答。\n");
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
                              List<RagQaLog> recentHistory, ResolvedReferences resolvedRefs) {
        StringBuilder sb = new StringBuilder();
        if (resolvedRefs != null && resolvedRefs.isScoped()) {
            sb.append("学生通过 @ 指定的参考范围：")
                    .append(String.join("、", resolvedRefs.labels()))
                    .append("\n\n");
        }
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
