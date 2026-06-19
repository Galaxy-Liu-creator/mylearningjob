package com.example.learning.questionset.dto;

/** admin 套题选择器项（含学科信息，含 0 题套题） */
public record AdminQuestionSetVO(Long taskId, String name, Long subjectId,
                                 String subjectName, long questionCount) {
}
