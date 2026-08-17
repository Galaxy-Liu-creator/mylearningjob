package com.example.learning.user.dto;

import com.example.learning.user.entity.User;

import java.time.LocalDateTime;

/**
 * 契约 0.5：UserVO。邮箱/手机号脱敏返回（stu***@example.com / 138****0000），前端不再自行脱敏。
 */
public record UserVO(Long id, String username, String nickname, String email, String phone,
                     boolean emailVerified, boolean phoneVerified,
                     String avatar, String bio, String role, boolean mustChangePassword, LocalDateTime createdAt) {

    public static UserVO from(User user) {
        return new UserVO(user.getId(), user.getUsername(), user.getNickname(),
                maskEmail(user.getEmail()), maskPhone(user.getPhone()),
                Boolean.TRUE.equals(user.getEmailVerified()), Boolean.TRUE.equals(user.getPhoneVerified()),
                user.getAvatar(), user.getBio(), user.getRole(), Boolean.TRUE.equals(user.getMustChangePassword()),
                user.getCreatedAt());
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.substring(0, Math.min(3, at)) + "***" + email.substring(at);
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        if (phone.length() != 11) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}
