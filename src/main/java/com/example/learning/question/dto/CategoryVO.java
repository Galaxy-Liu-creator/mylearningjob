package com.example.learning.question.dto;

import java.io.Serializable;
import java.util.List;

/**
 * 契约 0.5：CategoryVO = { id, name, parentId, sort, questionCount, children }
 * （@Cacheable 使用 JDK 序列化，需 implements Serializable）
 */
public record CategoryVO(Long id, String name, Long parentId, Integer sort,
                         long questionCount, List<CategoryVO> children) implements Serializable {
}
