package com.example.learning.question.dto;

import com.example.learning.question.entity.QuestionOption;

/**
 * 契约 0.5：OptionVO = { label: "A", content }
 */
public record OptionVO(String label, String content) {

    public static OptionVO from(QuestionOption option) {
        return new OptionVO(option.getLabel(), option.getContent());
    }
}
