package com.example.learning.assistant.controller;

import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AssistantReferenceOptionsVO;
import com.example.learning.assistant.dto.QaHistoryItemVO;
import com.example.learning.assistant.dto.QaSessionVO;
import com.example.learning.assistant.dto.SessionRenameRequest;
import com.example.learning.assistant.service.AssistantService;
import com.example.learning.common.result.Result;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 学科 AI 助教（RAG 问答，SSE 流式）。历史回溯以会话组织：列表/消息/重命名/删除。
 */
@RestController
@RequestMapping("/api/subjects/{subjectId}/assistant")
@RequiredArgsConstructor
public class AssistantController {

    private final AssistantService assistantService;

    /**
     * 提问：事件序列 session → sources（零命中不发）→ delta*n → done。
     * sessionId 为空表示新会话，后端自动创建并经 session 事件回传 id。
     */
    @PostMapping(value = "/ask", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> ask(@PathVariable Long subjectId,
                                             @Valid @RequestBody AskRequest request) {
        return assistantService.ask(SecurityUtils.currentUserId(), subjectId, request);
    }

    /** 可供「@」引用的当前学科讲义与题库列表 */
    @GetMapping("/references")
    public Result<AssistantReferenceOptionsVO> references(@PathVariable Long subjectId) {
        return Result.ok(assistantService.referenceOptions(subjectId));
    }

    /** 会话列表（按最近活跃倒序） */
    @GetMapping("/sessions")
    public Result<List<QaSessionVO>> sessions(@PathVariable Long subjectId) {
        return Result.ok(assistantService.sessions(SecurityUtils.currentUserId(), subjectId));
    }

    /** 会话内消息（时间正序） */
    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<QaHistoryItemVO>> sessionMessages(@PathVariable Long subjectId,
                                                         @PathVariable Long sessionId) {
        return Result.ok(assistantService.sessionMessages(SecurityUtils.currentUserId(), subjectId, sessionId));
    }

    /** 重命名会话 */
    @PutMapping("/sessions/{sessionId}")
    public Result<Void> renameSession(@PathVariable Long subjectId,
                                      @PathVariable Long sessionId,
                                      @Valid @RequestBody SessionRenameRequest request) {
        assistantService.renameSession(SecurityUtils.currentUserId(), subjectId, sessionId, request.title());
        return Result.ok();
    }

    /** 删除会话（连同其消息） */
    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(@PathVariable Long subjectId,
                                      @PathVariable Long sessionId) {
        assistantService.deleteSession(SecurityUtils.currentUserId(), subjectId, sessionId);
        return Result.ok();
    }
}
