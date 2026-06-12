package com.example.learning.question.service;

import java.util.Collection;
import java.util.Set;

/**
 * 收藏查询端口：由 study 模块提供实现（依赖倒置，保证 question 不 import study）。
 */
public interface FavoriteQuery {

    boolean isFavorite(Long userId, Long questionId);

    /** 批量查询：返回已收藏的 questionId 集合 */
    Set<Long> favoriteQuestionIds(Long userId, Collection<Long> questionIds);
}
