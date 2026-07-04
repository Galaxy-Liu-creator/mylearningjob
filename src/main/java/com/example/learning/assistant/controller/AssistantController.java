package com.example.learning.assistant.controller;

import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.service.AssistantService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * 学科 AI 助教（RAG 问答，SSE 流式）
 */
@RestController
@RequestMapping("/api/subjects/{subjectId}/assistant")
@RequiredArgsConstructor
public class AssistantController {

    private final AssistantService assistantService;

    /**
     * 提问：事件序列 sources → delta*n → done（0 命中：answer → done）
     */
    @PostMapping(value = "/ask", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> ask(@PathVariable Long subjectId,
                                             @Valid @RequestBody AskRequest request) {
        return assistantService.ask(SecurityUtils.currentUserId(), subjectId, request);
    }
}
