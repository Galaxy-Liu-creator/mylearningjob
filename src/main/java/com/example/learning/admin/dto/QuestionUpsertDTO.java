package com.example.learning.admin.dto;

import com.example.learning.question.dto.OptionVO;
import com.example.learning.question.entity.QuestionType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 契约 5.1：QuestionUpsertDTO
 */
public record QuestionUpsertDTO(
        @NotNull(message = "categoryId不能为空") Long categoryId,
        @NotNull(message = "type不能为空") QuestionType type,
        @NotBlank(message = "题干不能为空") String content,
        List<OptionVO> options,
        String answer,
        String referenceAnswer,
        String analysis,
        @NotNull(message = "difficulty不能为空")
        @Min(value = 1, message = "难度须为1-5") @Max(value = 5, message = "难度须为1-5")
        Integer difficulty,
        @NotNull(message = "status不能为空")
        @Min(value = 0, message = "status须为0或1") @Max(value = 1, message = "status须为0或1")
        Integer status,
        /** 套题（导入任务）id；新增/修改时把题目归入该套题。手工/Excel 题必填（前端强制） */
        Long setId) {
}
