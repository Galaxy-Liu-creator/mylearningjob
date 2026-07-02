package com.example.learning.questionset.controller;

import com.example.learning.common.result.Result;
import com.example.learning.question.dto.QuestionDetailVO;
import com.example.learning.questionset.dto.AdminQuestionSetVO;
import com.example.learning.questionset.dto.QuestionSetVO;
import com.example.learning.questionset.dto.RenameSetDTO;
import com.example.learning.questionset.service.QuestionSetService;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class QuestionSetController {

    private final QuestionSetService questionSetService;

    /** 学科套题列表 */
    @GetMapping("/api/subjects/{id}/question-sets")
    public Result<List<QuestionSetVO>> listBySubject(@PathVariable Long id) {
        return Result.ok(questionSetService.listBySubject(id));
    }

    /** 套题题目（practice 默认不含答案；view 含答案/解析） */
    @GetMapping("/api/question-sets/{taskId}/questions")
    public Result<List<QuestionDetailVO>> setQuestions(
            @PathVariable Long taskId,
            @RequestParam(required = false, defaultValue = "practice") String mode) {
        return Result.ok(questionSetService.setQuestions(taskId, mode, SecurityUtils.currentUserId()));
    }

    /** admin 套题选择器 */
    @GetMapping("/api/admin/question-sets")
    public Result<List<AdminQuestionSetVO>> listForAdmin() {
        return Result.ok(questionSetService.listForAdmin());
    }

    /** admin 重命名套题 */
    @PutMapping("/api/admin/question-sets/{taskId}")
    public Result<Void> renameSet(@PathVariable Long taskId, @Valid @RequestBody RenameSetDTO dto) {
        questionSetService.renameSet(taskId, dto.name());
        return Result.ok();
    }

    /** admin 删除套题（deleteQuestions=true 连同题目软删） */
    @DeleteMapping("/api/admin/question-sets/{taskId}")
    public Result<Void> deleteSet(@PathVariable Long taskId,
            @RequestParam(required = false, defaultValue = "false") boolean deleteQuestions) {
        questionSetService.deleteSet(taskId, deleteQuestions);
        return Result.ok();
    }
}
