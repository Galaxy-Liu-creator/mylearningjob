package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AnthropicMessageRequest;
import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.entity.RagQaLog;
import com.example.learning.assistant.repository.RagQaLogRepository;
import com.example.learning.assistant.retrieve.Retriever;
import com.example.learning.assistant.retrieve.Snippet;
import com.example.learning.assistant.service.AssistantAttachmentService.AttachmentContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;

/**
 * 学科 AI 助教（RAG）：LLM 查询改写 → 全文检索 TopK → 引用编号 Prompt → 流式回答。
 * SSE 事件：sources（命中片段 JSON）→ delta*n → done；0 命中且无附件发 answer + done（不调 LLM 生成）。
 * 支持随问题携带附件：文档抽取文本拼入提示词，图片走多模态 content block。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssistantService {

    static final int TOP_K = 6;
    static final String NO_HIT_ANSWER = "该学科的资料中没有找到与问题相关的内容，暂时无法回答。可以先上传相关学习资料，或换个问法试试。";

    private final AiClient aiClient;
    private final Retriever retriever;
    private final RagQaLogRepository qaLogRepository;
    private final AssistantAttachmentService attachmentService;
    private final ObjectMapper objectMapper;

    public Flux<ServerSentEvent<String>> ask(Long userId, Long subjectId, AskRequest request) {
        String query = rewriteQuery(request.question());
        List<Snippet> snippets = retriever.retrieve(subjectId, query, TOP_K);
        AttachmentContext attachments = attachmentService.buildContext(request.attachments());

        // 库内无命中且无附件：不调 LLM，直接固定答复；带附件时仍进入生成（就附件内容作答）
        if (snippets.isEmpty() && attachments.isEmpty()) {
            return Flux.just(sse("answer", NO_HIT_ANSWER), sse("done", ""))
                    .doOnComplete(() -> saveLog(userId, subjectId, request.question(), query, snippets, NO_HIT_ANSWER));
        }

        StringBuilder full = new StringBuilder();
        Flux<ServerSentEvent<String>> sourcesEvent = snippets.isEmpty()
                ? Flux.empty()
                : Flux.just(sse("sources", toJson(snippets)));
        return sourcesEvent
                .concatWith(streamAnswer(request, snippets, attachments)
                        .doOnNext(full::append)
                        .map(delta -> sse("delta", delta)))
                .concatWith(Mono.fromCallable(() -> {
                    saveLog(userId, subjectId, request.question(), query, snippets, full.toString());
                    return sse("done", "");
                }))
                .onErrorResume(e -> {
                    log.error("AI助教回答失败, subjectId={}", subjectId, e);
                    return Flux.just(sse("error", e.getMessage() == null ? "AI服务调用失败" : e.getMessage()));
                });
    }

    /** 无图片走纯文本调用；有图片时组装多模态 content block（图片在前、文本在后） */
    private Flux<String> streamAnswer(AskRequest request, List<Snippet> snippets, AttachmentContext attachments) {
        String system = systemPrompt(!attachments.isEmpty());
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

    private String systemPrompt(boolean hasAttachments) {
        if (!hasAttachments) {
            return """
                    你是学科 AI 助教。请只依据下面提供的编号资料片段回答学生问题。

                    要求：
                    1. 回答用 Markdown，条理清晰、面向学生讲解。
                    2. 引用资料时在句末标注编号，如 [1]、[2]；不得编造资料中没有的内容。
                    3. 如果资料片段不足以回答问题，明确说明"资料中未找到相关内容"，不要臆测。
                    """;
        }
        return """
                你是学科 AI 助教。请只依据下面提供的编号资料片段和学生上传的附件回答学生问题。

                要求：
                1. 回答用 Markdown，条理清晰、面向学生讲解。
                2. 引用资料片段时在句末标注编号，如 [1]、[2]；附件内容无需标注编号。不得编造资料和附件中没有的内容。
                3. 附件中的图片已作为图像输入提供，可直接分析其内容。
                4. 如果资料与附件都不足以回答问题，明确说明"资料中未找到相关内容"，不要臆测。
                """;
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

    private void saveLog(Long userId, Long subjectId, String question, String query,
                         List<Snippet> snippets, String answer) {
        try {
            RagQaLog qaLog = new RagQaLog();
            qaLog.setUserId(userId);
            qaLog.setSubjectId(subjectId);
            qaLog.setQuestion(question);
            qaLog.setRewrittenQuery(query);
            qaLog.setHitSnippetsJson(toJson(snippets));
            qaLog.setAnswer(answer);
            qaLogRepository.save(qaLog);
        } catch (Exception e) {
            log.warn("问答日志落库失败: {}", e.getMessage());
        }
    }

    private String toJson(List<Snippet> snippets) {
        try {
            return objectMapper.writeValueAsString(snippets);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    private ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }
}
