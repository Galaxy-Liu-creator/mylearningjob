package com.example.learning.study.service;

import com.example.learning.question.service.FavoriteQuery;
import com.example.learning.study.entity.UserFavorite;
import com.example.learning.study.repository.UserFavoriteRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * question 模块 FavoriteQuery 端口的 study 侧实现（依赖方向：study → question）。
 */
@Component
public class FavoriteQueryImpl implements FavoriteQuery {

    private final UserFavoriteRepository userFavoriteRepository;

    public FavoriteQueryImpl(UserFavoriteRepository userFavoriteRepository) {
        this.userFavoriteRepository = userFavoriteRepository;
    }

    @Override
    public boolean isFavorite(Long userId, Long questionId) {
        return userFavoriteRepository.existsByUserIdAndQuestionId(userId, questionId);
    }

    @Override
    public Set<Long> favoriteQuestionIds(Long userId, Collection<Long> questionIds) {
        if (questionIds == null || questionIds.isEmpty()) {
            return Set.of();
        }
        return userFavoriteRepository.findByUserIdAndQuestionIdIn(userId, questionIds).stream()
                .map(UserFavorite::getQuestionId)
                .collect(Collectors.toSet());
    }
}
