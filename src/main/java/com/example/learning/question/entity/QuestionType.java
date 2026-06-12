package com.example.learning.question.entity;

/**
 * 题型枚举（契约 0.4）。
 */
public enum QuestionType {

    SINGLE("单选"),
    MULTIPLE("多选"),
    JUDGE("判断"),
    ESSAY("大题");

    private final String label;

    QuestionType(String label) {
        this.label = label;
    }

    /** 中文标签（Excel 导入导出用） */
    public String getLabel() {
        return label;
    }

    /** 中文标签 → 枚举；不认识返回 null */
    public static QuestionType fromLabel(String label) {
        if (label == null) {
            return null;
        }
        String trimmed = label.trim();
        for (QuestionType type : values()) {
            if (type.label.equals(trimmed) || type.name().equalsIgnoreCase(trimmed)) {
                return type;
            }
        }
        return null;
    }
}
