package com.example.learning.question.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * 选项（仅单选/多选）。
 */
@Entity
@Table(name = "question_option", indexes = {
        @Index(name = "idx_option_question", columnList = "question_id")
})
@Getter
@Setter
public class QuestionOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    /** A/B/C/D/E/F */
    @Column(nullable = false, length = 1)
    private String label;

    @Column(nullable = false, length = 500)
    private String content;
}
