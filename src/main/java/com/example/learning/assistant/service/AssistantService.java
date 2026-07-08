package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AnthropicMessageRequest;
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

import java.time.LocalDateTime;
import java.util.ArrayList;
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
    /** 新会话标题取首问前缀的最大长度 */
    static final int TITLE_MAX_LEN = 20;

    private final AiClient aiClient;
    private final Retriever retriever;
    private final RagQaLogRepository qaLogRepository;
    private final RagQaSessionRepository sessionRepository;
    private final AssistantAttachmentService attachmentService;
    private final ObjectMapper objectMapper;

    public Flux<ServerSentEvent<String>> ask(Long userId, Long subjectId, AskRequest request) {
        RagQaSession session = resolveSession(userId, subjectId, request);
        String query = rewriteQuery(request.question());
        List<Snippet> snippets = retriever.retrieve(subjectId, query, TOP_K);
        AttachmentContext attachments = attachmentService.buildContext(request.attachments());

        StringBuilder full = new StringBuilder();
        Flux<ServerSentEvent<String>> sessionEvent =
                Flux.just(sse("session", toJson(Map.of("id", session.getId(), "title", session.getTitle()))));
        Flux<ServerSentEvent<String>> sourcesEvent = snippets.isEmpty()
                ? Flux.empty()
                : Flux.just(sse("sources", toJson(snippets)));
        return sessionEvent
                .concatWith(sourcesEvent)
                .concatWith(streamAnswer(request, snippets, attachments)
                        .doOnNext(full::append)
                        .map(delta -> sse("delta", delta)))
                .concatWith(Mono.fromCallable(() -> {
                    saveLog(session, request.question(), query, snippets, full.toString());
                    return sse("done", "");
                }))
                .onErrorResume(e -> {
                    log.error("AI助教回答失败, subjectId={}", subjectId, e);
                    return Flux.just(sse("error", e.getMessage() == null ? "AI服务调用失败" : e.getMessage()));
                });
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

    /** 新会话标题：取首问压缩空白后的前 20 字 */
    private String deriveTitle(String question) {
        String compact = question.strip().replaceAll("\\s+", " ");
        return compact.length() <= TITLE_MAX_LEN ? compact : compact.substring(0, TITLE_MAX_LEN);
    }

    // ---- 会话管理 ----

    public List<QaSessionVO> sessions(Long userId, Long subjectId) {
        return sessionRepository
                .findByUserIdAndSubjectIdOrderByUpdatedAtDesc(userId, subjectId, PageRequest.of(0, MAX_SESSIONS))
                .stream()
                .map(s -> new QaSessionVO(s.getId(), s.getTitle(), s.getCreatedAt(), s.getUpdatedAt()))
                .toList();
    }

    /** 会话内消息（时间正序），仅本人可见 */
    public List<QaHistoryItemVO> sessionMessages(Long userId, Long sessionId) {
        requireOwnedSession(userId, sessionId);
        return qaLogRepository.findBySessionIdOrderByIdAsc(sessionId).stream()
                .map(l -> new QaHistoryItemVO(l.getId(), l.getQuestion(), l.getAnswer(),
                        parseSnippets(l.getHitSnippetsJson()), l.getCreatedAt()))
                .toList();
    }

    public void renameSession(Long userId, Long sessionId, String title) {
        RagQaSession session = requireOwnedSession(userId, sessionId);
        session.setTitle(title.strip());
        sessionRepository.save(session);
    }

    @Transactional
    public void deleteSession(Long userId, Long sessionId) {
        RagQaSession session = requireOwnedSession(userId, sessionId);
        qaLogRepository.deleteBySessionId(sessionId);
        sessionRepository.delete(session);
    }

    private RagQaSession requireOwnedSession(Long userId, Long sessionId) {
        return sessionRepository.findById(sessionId)
                .filter(s -> s.getUserId().equals(userId))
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

    /** 无图片走纯文本调用；有图片时组装多模态 content block（图片在前、文本在后） */
    private Flux<String> streamAnswer(AskRequest request, List<Snippet> snippets, AttachmentContext attachments) {
        String system = systemPrompt(!snippets.isEmpty(), !attachments.isEmpty());
        String prompt = userPrompt(request, snippets, attachments.text());
        if (attachments.imageBlocks().isEmpty()) {
            return aiClient.chatCompletionStream(system, prompt);
        }
        List<Object> content = new ArrayList<>(attachments.imageBlocks());
        content.add(AnthropicMessageRequest.TextBlock.of(prompt));
        return aiClient.chatCompletionStream(system, (Object) content);
    }

    /**
     * LLM 查询改写：口语问题 → 检索关键词。轻量单次调用，失败降级为原句。
     */
    String rewriteQuery(String question) {
        try {
            String rewritten = aiClient.chatCompletion("""
                    你是检索查询改写器。把用户的口语化问题改写为适合全文检索的 3-5 个中文关键词，
                    关键词之间用空格分隔，每个关键词至少 2 个字。只输出关键词，不要任何解释。
                    """, question, false);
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
     * 系统提示词按检索/附件情况组合：
     * 有命中片段（学习资料+题库）→ 贴合资料回答并引用编号，资料外补充需注明；
     * 零命中 → 基于通用知识正常回答，但开头向学生声明未引用本学科资料。
     */
    private String systemPrompt(boolean hasSnippets, boolean hasAttachments) {
        StringBuilder sb = new StringBuilder("""
                你是学科 AI 助教，请用 Markdown 回答学生问题，条理清晰、面向学生讲解。

                要求：
                """);
        if (hasSnippets) {
            sb.append("- 优先依据提供的编号资料片段（学习资料与题库题目）回答，回答要贴合资料内容，引用资料时在句末标注编号，如 [1]、[2]。\n");
            sb.append("- 资料未覆盖的部分可以用你自己的知识补充，但需自然注明该部分为资料外的补充说明。\n");
        } else {
            sb.append("- 本学科资料库中没有与该问题直接相关的内容：请基于你自己的知识正常、完整地回答问题，并在回答开头用一句话说明本次回答未引用本学科资料（例如「说明：本学科资料中暂无直接相关内容，以下回答基于通用知识。」）。\n");
        }
        if (hasAttachments) {
            sb.append("- 学生随问题上传了附件（图片已作为图像输入提供），可直接结合附件内容回答；附件内容无需标注引用编号。\n");
        }
        sb.append("- 不确定的内容如实说明，不要编造。\n");
        return sb.toString();
    }

    private String userPrompt(AskRequest request, List<Snippet> snippets, String attachmentText) {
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
        if (request.history() != null && !request.history().isEmpty()) {
            sb.append("最近对话：\n");
            request.history().stream()
                    .limit(3)
                    .forEach(h -> sb.append("问：").append(h.q()).append("\n答：").append(abbreviate(h.a())).append('\n'));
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
                         List<Snippet> snippets, String answer) {
        try {
            RagQaLog qaLog = new RagQaLog();
            qaLog.setUserId(session.getUserId());
            qaLog.setSubjectId(session.getSubjectId());
            qaLog.setSessionId(session.getId());
            qaLog.setQuestion(question);
            qaLog.setRewrittenQuery(query);
            qaLog.setHitSnippetsJson(toJson(snippets));
            qaLog.setAnswer(answer);
            qaLogRepository.save(qaLog);
            // 刷新会话活跃时间，使其排到会话列表最前
            session.setUpdatedAt(LocalDateTime.now());
            sessionRepository.save(session);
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
