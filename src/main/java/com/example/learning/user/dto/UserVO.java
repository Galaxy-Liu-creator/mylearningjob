package com.example.learning.user.dto;

import com.example.learning.user.entity.User;

import java.time.LocalDateTime;

/**
 * 契约 0.5：UserVO = { id, username, nickname, email, avatar, role, createdAt }
 */
public record UserVO(Long id, String username, String nickname, String email,
                     String avatar, String role, LocalDateTime createdAt) {

    public static UserVO from(User user) {
        return new UserVO(user.getId(), user.getUsername(), user.getNickname(),
                user.getEmail(), user.getAvatar(), user.getRole(), user.getCreatedAt());
    }
}
